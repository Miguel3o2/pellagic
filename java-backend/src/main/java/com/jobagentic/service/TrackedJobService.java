package com.jobagentic.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.SaveTrackedJobRequest;
import com.jobagentic.dto.TrackedJobDetailResponse;
import com.jobagentic.dto.TrackedJobEventResponse;
import com.jobagentic.dto.TrackedJobResponse;
import com.jobagentic.dto.UpdateTrackedJobRequest;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.TrackedJobEvent;
import com.jobagentic.model.TrackedJobEventKind;
import com.jobagentic.model.TrackedJobStatus;
import com.jobagentic.model.User;
import com.jobagentic.repository.TrackedJobEventRepository;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.util.Timestamps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Saved evaluations and the application pipeline around them.
 *
 * <p>The evaluation report is stored as opaque JSON rather than as a typed
 * {@code EvaluationReport}. That is deliberate: this is history, and history has
 * to outlive the shape it was written in. If the report grows a field next year,
 * old rows still read back exactly as they were saved.
 *
 * <p>Every method takes the owner's id and scopes its query by it, so no caller
 * can reach a row that is not theirs by guessing an id.
 */
@Service
public class TrackedJobService {

    /**
     * A ceiling, not a plan. It stops one account growing the table without
     * bound; five hundred roles is far past the point where a list is useful.
     */
    static final int MAX_TRACKED_JOBS = 500;

    private static final Set<String> SOURCES = Set.of(
        "LIBRARY", "PASTED", "EVALUATION", "SOURCED",
        "LINKEDIN", "INDEED", "GLASSDOOR", "JOBSTREET",
        "IMPORTED", "CAPTURED", "OTHER");

    private final TrackedJobRepository repository;
    private final TrackedJobEventRepository events;
    private final ObjectMapper objectMapper;
    private final UserRepository users;
    private final ResumeCorpusStore corpus;
    private final KeywordEffectivenessService keywordEffectiveness;

    public TrackedJobService(TrackedJobRepository repository,
                             TrackedJobEventRepository events,
                             ObjectMapper objectMapper,
                             UserRepository users,
                             ResumeCorpusStore corpus,
                             KeywordEffectivenessService keywordEffectiveness) {
        this.repository = repository;
        this.events = events;
        this.objectMapper = objectMapper;
        this.users = users;
        this.corpus = corpus;
        this.keywordEffectiveness = keywordEffectiveness;
    }

    @Transactional(readOnly = true)
    public List<TrackedJobResponse> list(Long userId) {
        return repository.findByUserIdOrderByUpdatedAtDescIdDesc(userId).stream()
            .map(TrackedJobService::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public Optional<TrackedJobDetailResponse> find(Long userId, Long id) {
        return repository.findByIdAndUserId(id, userId).map(this::toDetail);
    }

    /**
     * A role's history, oldest first. Reached only through a role the caller
     * owns, so the check that guards the row guards the log with it.
     */
    @Transactional(readOnly = true)
    public Optional<List<TrackedJobEventResponse>> timeline(Long userId, Long id) {
        if (repository.findByIdAndUserId(id, userId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(events.findByTrackedJobIdOrderByCreatedAtAscIdAsc(id).stream()
            .map(TrackedJobService::toEventResponse)
            .toList());
    }

    /**
     * Saves a role, or refreshes the one already saved for the same posting.
     *
     * <p>"Same" means the same {@code jobUrl} when there is one, and the same
     * title and company otherwise — so re-running an evaluation after editing
     * the resume updates the row instead of piling up near-identical ones.
     */
    @Transactional
    public Saved save(Long userId, SaveTrackedJobRequest request) {
        JsonNode report = request.getReport();

        String title = firstNonBlank(request.getJobTitle(), reportJobText(report, "title"));
        String company = firstNonBlank(request.getCompany(), reportJobText(report, "company"));
        if (title == null && company == null) {
            throw new IllegalArgumentException("A tracked role needs at least a job title or a company.");
        }

        String location = limit(firstNonBlank(request.getLocation(), reportJobText(report, "location")), 255, "Location");
        String url = limit(trimToNull(request.getJobUrl()), 1024, "Job link");
        String description = limit(
            firstNonBlank(request.getJobDescription(), reportJobText(report, "description")), 100000, "Job description");
        String resumeName = limit(
            firstNonBlank(request.getResumeName(), reportText(report, "resumeName")), 255, "Resume name");
        String notes = limit(trimToNull(request.getNotes()), 4000, "Notes");
        title = limit(title, 255, "Job title");
        company = limit(company, 255, "Company");
        String source = normaliseSource(request.getSource());

        TrackedJobStatus requestedStatus = parseOptionalStatus(request.getStatus());

        TrackedJob row = findMatch(userId, title, company, url).orElse(null);
        boolean created = row == null;
        String previousStatus = created ? null : row.getStatus();

        if (created) {
            if (repository.countByUserId(userId) >= MAX_TRACKED_JOBS) {
                throw new IllegalArgumentException("This account is already tracking " + MAX_TRACKED_JOBS
                    + " roles. Archive or remove a few before saving more.");
            }
            row = TrackedJob.builder().userId(userId).build();
        }

        if (title != null) {
            row.setJobTitle(title);
        }
        if (company != null) {
            row.setCompany(company);
        }
        if (location != null) {
            row.setLocation(location);
        }
        if (url != null) {
            row.setJobUrl(url);
        }
        if (description != null) {
            row.setJobDescription(description);
        }
        if (request.getEasyApply() != null) {
            row.setEasyApply(request.getEasyApply());
        }
        if (request.getPostedAt() != null) {
            row.setPostedAt(request.getPostedAt());
        }
        if (resumeName != null) {
            row.setResumeName(resumeName);
        }
        if (notes != null) {
            row.setNotes(notes);
        }
        if (source != null) {
            row.setSource(source);
        } else if (created) {
            row.setSource("PASTED");
        }
        if (requestedStatus != null) {
            row.setStatus(requestedStatus.name());
            if (becameApplied(requestedStatus, previousStatus)) {
                row.setAppliedAt(Timestamps.now());
            }
        }

        if (report != null && !report.isNull()) {
            String json = writeJson(report);
            row.setReportJson(limit(json, 100000, "Report"));

            Integer overall = reportInt(report, "overall");
            Integer confidence = reportInt(report, "confidence");
            String verdict = reportText(report, "verdict");
            if (overall != null) {
                row.setOverall(overall);
            }
            if (confidence != null) {
                row.setConfidence(confidence);
            }
            if (verdict != null) {
                row.setVerdict(verdict);
            }
        }

        TrackedJob stored = repository.save(row);

        // The history is written from the same decision that produced the row,
        // in the same transaction, so the two can never tell different stories.
        if (created) {
            record(userId, stored, TrackedJobEventKind.CREATED, null, stored.getStatus());
            if (requestedStatus != null) {
                recordProgressOutcome(userId, stored, stored.getStatus(), null);
            }
        } else if (requestedStatus != null && !requestedStatus.name().equals(previousStatus)) {
            record(userId, stored, TrackedJobEventKind.STATUS_CHANGE, previousStatus, stored.getStatus());
            recordProgressOutcome(userId, stored, stored.getStatus(), previousStatus);
        }

        return new Saved(toResponse(stored), created);
    }

    /** Moves a role along the pipeline. Only the owner's row is reachable. */
    @Transactional
    public Optional<TrackedJobResponse> update(Long userId, Long id, UpdateTrackedJobRequest request) {
        TrackedJob row = repository.findByIdAndUserId(id, userId).orElse(null);
        if (row == null) {
            return Optional.empty();
        }

        if (request.getStatus() == null || request.getStatus().isBlank()) {
            throw new IllegalArgumentException("A status is required. Expected one of: " + TrackedJobStatus.names() + ".");
        }
        TrackedJobStatus status = TrackedJobStatus.parse(request.getStatus())
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown status \"" + request.getStatus() + "\". Expected one of: " + TrackedJobStatus.names() + "."));

        String previousStatus = row.getStatus();
        row.setStatus(status.name());
        if (becameApplied(status, previousStatus)) {
            row.setAppliedAt(Timestamps.now());
        }

        // Present-but-empty clears the notes; absent leaves them alone.
        if (request.getNotes() != null) {
            row.setNotes(limit(trimToNull(request.getNotes()), 4000, "Notes"));
        }

        TrackedJob stored = repository.save(row);
        if (!status.name().equals(previousStatus)) {
            record(userId, stored, TrackedJobEventKind.STATUS_CHANGE, previousStatus, status.name());
            recordProgressOutcome(userId, stored, status.name(), previousStatus);
        }

        return Optional.of(toResponse(stored));
    }

    /**
     * Records that an application for this role has gone out.
     *
     * <p>This is the pipeline's side of a reported submission, and it is
     * deliberately narrow: a role still at SAVED becomes APPLIED, and the applied
     * date is stamped if it had none. A role the customer has already moved
     * further along is left where it is — an application reported late must not
     * drag an interview back to APPLIED. The date is still stamped, because it is
     * the day the application actually went out.
     *
     * <p>Written in the caller's transaction. An application that is recorded as
     * submitted and a role that is still SAVED would be a lie in one of the two
     * tables.
     */
    @Transactional
    public void markApplied(Long userId, Long trackedJobId) {
        TrackedJob row = repository.findByIdAndUserId(trackedJobId, userId).orElse(null);
        if (row == null) {
            return;
        }

        String previousStatus = row.getStatus();
        boolean moved = TrackedJobStatus.SAVED.name().equals(previousStatus);
        if (moved) {
            row.setStatus(TrackedJobStatus.APPLIED.name());
        }
        if (row.getAppliedAt() == null) {
            row.setAppliedAt(Timestamps.now());
        }

        TrackedJob stored = repository.save(row);
        if (moved) {
            record(userId, stored, TrackedJobEventKind.STATUS_CHANGE, previousStatus, stored.getStatus());
        }
    }

    /**
     * Turns an interview or offer into de-identified keyword evidence.
     *
     * <p>Only consented reports carry {@code consentToTraining}; the corpus store
     * checks that flag before writing. Nothing here changes the score or the AI
     * gate — outcome rows are separate evidence, and the deterministic report
     * remains authoritative.
     */
    private void recordProgressOutcome(Long userId,
                                       TrackedJob row,
                                       String status,
                                       String previousStatus) {
        if (status == null || status.equals(previousStatus)) {
            return;
        }
        if (!TrackedJobStatus.INTERVIEWING.name().equals(status)
            && !TrackedJobStatus.OFFER.name().equals(status)) {
            return;
        }
        if (row.getReportJson() == null || row.getReportJson().isBlank()) {
            return;
        }
        User user = users.findById(userId).orElse(null);
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            return;
        }
        boolean recorded = corpus.recordOutcome(
            ResumeCorpusStore.subjectHash(user.getEmail()),
            row.getId(),
            status,
            row.getReportJson()
        );
        if (recorded) {
            keywordEffectiveness.refresh();
        }
    }

    @Transactional
    public boolean delete(Long userId, Long id) {
        TrackedJob row = repository.findByIdAndUserId(id, userId).orElse(null);
        if (row == null) {
            return false;
        }
        repository.delete(row);
        return true;
    }

    /**
     * The row already saved for this posting, if there is one. The url wins when
     * present because it is the strongest identity a posting has.
     */
    private Optional<TrackedJob> findMatch(Long userId, String title, String company, String url) {
        if (url != null) {
            List<TrackedJob> byUrl = repository.findByUserIdAndJobUrlOrderByIdAsc(userId, url);
            if (!byUrl.isEmpty()) {
                return Optional.of(byUrl.get(0));
            }
        }
        if (title != null) {
            List<TrackedJob> byName = repository.findByUserIdAndJobTitleAndCompanyOrderByIdAsc(userId, title, company);
            if (!byName.isEmpty()) {
                return Optional.of(byName.get(0));
            }
        }
        return Optional.empty();
    }

    private static TrackedJobResponse toResponse(TrackedJob row) {
        return TrackedJobResponse.builder()
            .id(row.getId())
            .jobTitle(row.getJobTitle())
            .company(row.getCompany())
            .location(row.getLocation())
            .jobUrl(row.getJobUrl())
            .source(row.getSource())
            .easyApply(row.isEasyApply())
            .postedAt(row.getPostedAt() == null ? null : row.getPostedAt().toString())
            .resumeName(row.getResumeName())
            .overall(row.getOverall())
            .confidence(row.getConfidence())
            .verdict(row.getVerdict())
            .status(row.getStatus())
            .appliedAt(iso(row.getAppliedAt()))
            .notes(row.getNotes())
            .hasReport(row.getReportJson() != null && !row.getReportJson().isBlank())
            .createdAt(iso(row.getCreatedAt()))
            .updatedAt(iso(row.getUpdatedAt()))
            .build();
    }

    private static TrackedJobEventResponse toEventResponse(TrackedJobEvent event) {
        return TrackedJobEventResponse.builder()
            .kind(event.getKind())
            .fromStatus(event.getFromStatus())
            .toStatus(event.getToStatus())
            .note(event.getNote())
            .at(iso(event.getCreatedAt()))
            .build();
    }

    /** Appends to a role's history. Only ever called next to the change itself. */
    private void record(Long userId, TrackedJob row, TrackedJobEventKind kind,
                        String fromStatus, String toStatus) {
        events.save(TrackedJobEvent.builder()
            .trackedJobId(row.getId())
            .userId(userId)
            .kind(kind.name())
            .fromStatus(fromStatus)
            .toStatus(toStatus)
            .build());
    }

    /**
     * Whether this transition is an arrival at APPLIED — becoming it now, having
     * not been it a moment ago. Re-entering the status counts, because a role
     * put back into APPLIED has a new wait to measure. Staying in it does not,
     * or editing a note would reset the clock the follow-up is judged against.
     */
    private static boolean becameApplied(TrackedJobStatus status, String previousStatus) {
        return status == TrackedJobStatus.APPLIED && !TrackedJobStatus.APPLIED.name().equals(previousStatus);
    }

    private TrackedJobDetailResponse toDetail(TrackedJob row) {
        return TrackedJobDetailResponse.builder()
            .job(toResponse(row))
            .jobDescription(row.getJobDescription())
            .report(readJson(row.getReportJson()))
            .build();
    }

    private static String normaliseSource(String source) {
        String value = trimToNull(source);
        if (value == null) {
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        return SOURCES.contains(upper) ? upper : "PASTED";
    }

    private static TrackedJobStatus parseOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return TrackedJobStatus.parse(status)
            .orElseThrow(() -> new IllegalArgumentException(
                "Unknown status \"" + status + "\". Expected one of: " + TrackedJobStatus.names() + "."));
    }

    private String writeJson(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The report could not be stored.", e);
        }
    }

    /** Corrupt history reads as "no report" rather than failing the whole list. */
    private JsonNode readJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String reportText(JsonNode report, String field) {
        if (report == null || report.isNull()) {
            return null;
        }
        return trimToNull(report.path(field).asText(null));
    }

    private static String reportJobText(JsonNode report, String field) {
        if (report == null || report.isNull()) {
            return null;
        }
        return trimToNull(report.path("job").path(field).asText(null));
    }

    private static Integer reportInt(JsonNode report, String field) {
        if (report == null || report.isNull()) {
            return null;
        }
        JsonNode value = report.path(field);
        return value.isNumber() ? value.asInt() : null;
    }

    private static String firstNonBlank(String first, String fallback) {
        String value = trimToNull(first);
        return value != null ? value : fallback;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Refuses an over-long field up front, so the database never has to. */
    private static String limit(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new IllegalArgumentException(field + " is longer than " + max + " characters.");
        }
        return value;
    }

    private static String iso(LocalDateTime value) {
        return value == null ? null : value.toString();
    }

    /** The stored row, and whether this call created it rather than refreshing one. */
    public record Saved(TrackedJobResponse job, boolean created) {
    }
}
