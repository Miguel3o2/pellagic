package com.jobagentic.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.dto.ApplicationRunDetailResponse;
import com.jobagentic.dto.ApplicationRunEventResponse;
import com.jobagentic.dto.ApplicationRunResponse;
import com.jobagentic.dto.CoverLetterRequest;
import com.jobagentic.dto.CoverLetterResponse;
import com.jobagentic.exception.ConflictException;
import com.jobagentic.model.ApplicationChannel;
import com.jobagentic.model.ApplicationPacket;
import com.jobagentic.model.ApplicationRun;
import com.jobagentic.model.ApplicationRunEvent;
import com.jobagentic.model.ApplicationRunEventKind;
import com.jobagentic.model.ApplicationState;
import com.jobagentic.model.EvaluationReport;
import com.jobagentic.model.Resume;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.User;
import com.jobagentic.repository.ApplicationRunEventRepository;
import com.jobagentic.repository.ApplicationRunRepository;
import com.jobagentic.repository.ResumeRepository;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.repository.UserRepository;
import com.jobagentic.util.Hashes;
import com.jobagentic.util.Timestamps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Applications: prepared, authorised, then reported.
 *
 * <p>Three properties hold this together, and each one protects the customer:
 *
 * <ul>
 *   <li><b>The packet is frozen.</b> The resume text, its hash, the letter and
 *       the destination are serialised once. The hash of those bytes is what the
 *       customer confirms, so an approval can never drift from what is sent.</li>
 *   <li><b>Nothing is sent without confirmation.</b> PREPARED can only confirm
 *       with the matching hash; only CONFIRMED can become SUBMITTED.</li>
 *   <li><b>One application per role and channel.</b> A submitted attempt blocks
 *       another, and a retry after failure or cancellation takes the next
 *       attempt number under a unique key.</li>
 * </ul>
 *
 * <p>This service does not know how to submit. It records a submission the
 * customer-present browser reports. That is deliberate: the alternative is
 * storing job-board passwords and defeating CAPTCHAs to impersonate the
 * candidate, which is neither safe nor honest.
 */
@Service
public class ApplicationService {

    private final ApplicationRunRepository runs;
    private final ApplicationRunEventRepository events;
    private final TrackedJobRepository trackedJobs;
    private final ResumeRepository resumes;
    private final UserRepository users;
    private final CoverLetterService coverLetters;
    private final TrackedJobService trackedJobService;
    private final ObjectMapper objectMapper;

    public ApplicationService(ApplicationRunRepository runs,
                              ApplicationRunEventRepository events,
                              TrackedJobRepository trackedJobs,
                              ResumeRepository resumes,
                              UserRepository users,
                              CoverLetterService coverLetters,
                              TrackedJobService trackedJobService,
                              ObjectMapper objectMapper) {
        this.runs = runs;
        this.events = events;
        this.trackedJobs = trackedJobs;
        this.resumes = resumes;
        this.users = users;
        this.coverLetters = coverLetters;
        this.trackedJobService = trackedJobService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<ApplicationRunResponse> list(Long userId) {
        return runs.findByUserIdOrderByCreatedAtDescIdDesc(userId).stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public Optional<ApplicationRunDetailResponse> find(Long userId, Long id) {
        return runs.findByIdAndUserId(id, userId).map(this::toDetail);
    }

    @Transactional(readOnly = true)
    public Optional<List<ApplicationRunEventResponse>> timeline(Long userId, Long id) {
        if (runs.findByIdAndUserId(id, userId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(events.findByRunIdOrderByCreatedAtAscIdAsc(id).stream()
            .map(ApplicationService::toEventResponse)
            .toList());
    }

    /**
     * Freezes a packet for the current resume and returns the run.
     *
     * <p>Idempotent while an attempt is open: asking twice returns the same run,
     * because re-preparing would either duplicate the work or silently replace a
     * packet the customer may already be reviewing. A submitted attempt is
     * refused outright — a second application to the same role is a duplicate,
     * and duplicates get people filtered out. A failed or cancelled attempt is
     * finished, so the next call starts the next attempt.
     *
     * <p>{@code synchronized} on this instance is the single-instance guard
     * against two clicks racing the open-run check. Like the rate limiter, it is
     * honest about being one process; the unique idempotency key is the database
     * backstop.
     */
    @Transactional
    public synchronized Optional<Prepared> prepare(Long userId, Long trackedJobId) {
        TrackedJob job = trackedJobs.findByIdAndUserId(trackedJobId, userId).orElse(null);
        if (job == null) {
            return Optional.empty();
        }

        String channel = ApplicationChannel.EXTENSION.name();
        List<ApplicationRun> existing = runs.findByTrackedJobIdAndChannelOrderByIdAsc(trackedJobId, channel);

        for (ApplicationRun run : existing) {
            if (ApplicationState.SUBMITTED.name().equals(run.getState())) {
                throw new ConflictException(
                    "You have already applied to this role. A second application would be a duplicate.");
            }
        }
        for (ApplicationRun run : existing) {
            if (ApplicationState.PREPARED.name().equals(run.getState())
                || ApplicationState.CONFIRMED.name().equals(run.getState())) {
                return Optional.of(new Prepared(toDetail(run), false));
            }
        }

        if (job.getReportJson() == null || job.getReportJson().isBlank()) {
            throw new ConflictException(
                "Score this role before preparing an application. An application needs a report to write from.");
        }
        if (job.getJobUrl() == null || job.getJobUrl().isBlank()) {
            throw new ConflictException(
                "This role has no link to apply on. Add the posting link to the tracker first.");
        }

        List<Resume> versions = resumes.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        if (versions.isEmpty()) {
            throw new ConflictException("Save a resume to your account before preparing an application.");
        }
        Resume resume = versions.get(0);

        EvaluationReport report;
        try {
            report = objectMapper.readValue(job.getReportJson(), EvaluationReport.class);
        } catch (JsonProcessingException e) {
            throw new ConflictException("The report saved for this role cannot be read. Score it again.");
        }

        String candidateName = users.findById(userId).map(User::getName).orElse(null);
        CoverLetterResponse letter = coverLetters.draft(CoverLetterRequest.builder()
            .report(report)
            .candidateName(candidateName)
            .build());

        LocalDateTime now = Timestamps.now();
        ApplicationPacket packet = new ApplicationPacket(
            job.getId(),
            job.getJobTitle(),
            job.getCompany(),
            job.getLocation(),
            job.getJobUrl(),
            resume.getId(),
            resume.getName(),
            resume.getContent(),
            resume.getContentHash(),
            letter.getLetter(),
            List.of(),
            channel,
            now);

        String json = writePacket(packet);
        ApplicationRun run = ApplicationRun.builder()
            .userId(userId)
            .trackedJobId(job.getId())
            .resumeId(resume.getId())
            .channel(channel)
            .state(ApplicationState.PREPARED.name())
            .attempt(existing.size())
            .idempotencyKey(userId + ":" + job.getId() + ":" + channel + ":" + existing.size())
            .packetHash(Hashes.sha256(json))
            .packetJson(json)
            .createdAt(now)
            .build();

        ApplicationRun saved = runs.save(run);
        record(userId, saved, ApplicationRunEventKind.PREPARED, null, ApplicationState.PREPARED,
            "Packet prepared for review.");
        return Optional.of(new Prepared(toDetail(saved), true));
    }

    /**
     * Records the customer's authorisation of one exact packet. The hash has to
     * match what was prepared; anything else means the client is approving
     * something it did not display.
     */
    @Transactional
    public Optional<ApplicationRunDetailResponse> confirm(Long userId, Long id, String packetHash) {
        ApplicationRun run = runs.findByIdAndUserId(id, userId).orElse(null);
        if (run == null) {
            return Optional.empty();
        }
        requireState(run, ApplicationState.PREPARED,
            "This application is " + run.getState() + ". Only a prepared application can be confirmed.");
        String approved = packetHash == null ? "" : packetHash.trim();
        if (!approved.equals(run.getPacketHash())) {
            throw new IllegalArgumentException(
                "The packet you approved is not the packet that was prepared. Reload it and review it again.");
        }

        run.setState(ApplicationState.CONFIRMED.name());
        run.setConfirmedAt(Timestamps.now());
        ApplicationRun stored = runs.save(run);
        record(userId, stored, ApplicationRunEventKind.CONFIRMED, ApplicationState.PREPARED,
            ApplicationState.CONFIRMED, "Authorised by the customer.");
        return Optional.of(toDetail(stored));
    }

    /**
     * Records that the customer's browser submitted the confirmed packet.
     *
     * <p>This is the one transition that changes the tracker: the role moves to
     * APPLIED and its applied date is stamped, unless the customer has already
     * moved it further along. Both writes are in this transaction, so a role can
     * never be marked applied without an application behind it, or the reverse.
     */
    @Transactional
    public Optional<ApplicationRunResponse> markSubmitted(Long userId, Long id) {
        ApplicationRun run = runs.findByIdAndUserId(id, userId).orElse(null);
        if (run == null) {
            return Optional.empty();
        }
        requireState(run, ApplicationState.CONFIRMED,
            "This application is " + run.getState()
                + ". Only a confirmed application can be reported submitted.");

        run.setState(ApplicationState.SUBMITTED.name());
        run.setSubmittedAt(Timestamps.now());
        ApplicationRun stored = runs.save(run);
        record(userId, stored, ApplicationRunEventKind.SUBMITTED, ApplicationState.CONFIRMED,
            ApplicationState.SUBMITTED, "Reported submitted from the browser.");
        trackedJobService.markApplied(userId, stored.getTrackedJobId());
        return Optional.of(toResponse(stored));
    }

    /** The browser could not complete a confirmed submission. A retry is allowed. */
    @Transactional
    public Optional<ApplicationRunResponse> markFailed(Long userId, Long id, String reason) {
        ApplicationRun run = runs.findByIdAndUserId(id, userId).orElse(null);
        if (run == null) {
            return Optional.empty();
        }
        requireState(run, ApplicationState.CONFIRMED,
            "This application is " + run.getState()
                + ". Only a confirmed application can be reported failed.");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A failure needs a reason.");
        }

        String detail = reason.trim();
        run.setState(ApplicationState.FAILED.name());
        run.setFailureReason(detail);
        ApplicationRun stored = runs.save(run);
        record(userId, stored, ApplicationRunEventKind.FAILED, ApplicationState.CONFIRMED,
            ApplicationState.FAILED, detail);
        return Optional.of(toResponse(stored));
    }

    /** Stops an attempt before anything was sent. */
    @Transactional
    public Optional<ApplicationRunResponse> cancel(Long userId, Long id) {
        ApplicationRun run = runs.findByIdAndUserId(id, userId).orElse(null);
        if (run == null) {
            return Optional.empty();
        }
        if (!ApplicationState.PREPARED.name().equals(run.getState())
            && !ApplicationState.CONFIRMED.name().equals(run.getState())) {
            throw new ConflictException(
                "This application is " + run.getState() + ". A finished application cannot be cancelled.");
        }

        ApplicationState from = ApplicationState.valueOf(run.getState());
        run.setState(ApplicationState.CANCELLED.name());
        ApplicationRun stored = runs.save(run);
        record(userId, stored, ApplicationRunEventKind.CANCELLED, from, ApplicationState.CANCELLED,
            from == ApplicationState.CONFIRMED
                ? "Cancelled after confirmation, before submission."
                : "Cancelled before submission.");
        return Optional.of(toResponse(stored));
    }

    private static void requireState(ApplicationRun run, ApplicationState expected, String message) {
        if (!expected.name().equals(run.getState())) {
            throw new ConflictException(message);
        }
    }

    private String writePacket(ApplicationPacket packet) {
        try {
            return objectMapper.writeValueAsString(packet);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The application packet could not be stored.", e);
        }
    }

    private ApplicationPacket readPacket(String json) {
        try {
            return objectMapper.readValue(json, ApplicationPacket.class);
        } catch (JsonProcessingException e) {
            // A stored packet that no longer parses is corrupt data, not a client
            // mistake. It must not be silently presented as an empty application.
            throw new IllegalStateException("The stored application packet cannot be read.", e);
        }
    }

    private ApplicationRunDetailResponse toDetail(ApplicationRun run) {
        return ApplicationRunDetailResponse.builder()
            .run(toResponse(run))
            .packet(readPacket(run.getPacketJson()))
            .build();
    }

    private ApplicationRunResponse toResponse(ApplicationRun run) {
        JsonNode packet = readPacketNode(run.getPacketJson());
        return ApplicationRunResponse.builder()
            .id(run.getId())
            .trackedJobId(run.getTrackedJobId())
            .jobTitle(text(packet, "jobTitle"))
            .company(text(packet, "company"))
            .jobUrl(text(packet, "jobUrl"))
            .channel(run.getChannel())
            .state(run.getState())
            .attempt(run.getAttempt())
            .packetHash(run.getPacketHash())
            .resumeId(run.getResumeId())
            .resumeName(text(packet, "resumeName"))
            .failureReason(run.getFailureReason())
            .createdAt(iso(run.getCreatedAt()))
            .confirmedAt(iso(run.getConfirmedAt()))
            .submittedAt(iso(run.getSubmittedAt()))
            .build();
    }

    /**
     * The role's identity for a list row comes from the packet, not from a join:
     * it is the title and company that were actually applied to, which is the
     * only version history can honestly show.
     */
    private JsonNode readPacketNode(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            // A corrupt packet degrades the identity fields to null rather than
            // failing the whole list; the run itself is still listed.
            return objectMapper.createObjectNode();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private void record(Long userId, ApplicationRun run, ApplicationRunEventKind kind,
                        ApplicationState from, ApplicationState to, String detail) {
        events.save(ApplicationRunEvent.builder()
            .runId(run.getId())
            .userId(userId)
            .kind(kind.name())
            .fromState(from == null ? null : from.name())
            .toState(to == null ? null : to.name())
            .detail(detail)
            .createdAt(Timestamps.now())
            .build());
    }

    private static ApplicationRunEventResponse toEventResponse(ApplicationRunEvent event) {
        return ApplicationRunEventResponse.builder()
            .kind(event.getKind())
            .fromState(event.getFromState())
            .toState(event.getToState())
            .detail(event.getDetail())
            .at(iso(event.getCreatedAt()))
            .build();
    }

    private static String iso(LocalDateTime value) {
        return value == null ? null : value.toString();
    }

    /** The run that was prepared, and whether this call created it. */
    public record Prepared(ApplicationRunDetailResponse run, boolean created) {
    }
}
