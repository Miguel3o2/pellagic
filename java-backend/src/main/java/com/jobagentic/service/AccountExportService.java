package com.jobagentic.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.model.ApplicationProfile;
import com.jobagentic.model.ApplicationRun;
import com.jobagentic.model.ApplicationRunEvent;
import com.jobagentic.model.ApplicationTask;
import com.jobagentic.model.Resume;
import com.jobagentic.model.SourcedJob;
import com.jobagentic.model.SourcedJobMatch;
import com.jobagentic.model.Subscription;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.TrackedJobEvent;
import com.jobagentic.model.User;
import com.jobagentic.repository.ApplicationProfileRepository;
import com.jobagentic.repository.ApplicationRunEventRepository;
import com.jobagentic.repository.ApplicationRunRepository;
import com.jobagentic.repository.ApplicationTaskRepository;
import com.jobagentic.repository.ResumeRepository;
import com.jobagentic.repository.SourcedJobMatchRepository;
import com.jobagentic.repository.SourcedJobRepository;
import com.jobagentic.repository.SubscriptionRepository;
import com.jobagentic.repository.TrackedJobEventRepository;
import com.jobagentic.repository.TrackedJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Assembles everything the service holds about one account into a portable JSON
 * document.
 *
 * <p>The export is built field by field rather than by serialising entities. A
 * new column on {@link User} is therefore not published by accident: password
 * hashes, verification codes, reset codes and provider identifiers have no line
 * here, and a future secret would need someone to add it deliberately. Every
 * query is scoped by the caller's id, so the document cannot contain another
 * account's rows.
 */
@Service
public class AccountExportService {

    private final ObjectMapper objectMapper;
    private final ResumeRepository resumes;
    private final TrackedJobRepository trackedJobs;
    private final TrackedJobEventRepository trackedJobEvents;
    private final SourcedJobMatchRepository sourcedJobMatches;
    private final SourcedJobRepository sourcedJobs;
    private final ApplicationProfileRepository applicationProfiles;
    private final ApplicationTaskRepository applicationTasks;
    private final ApplicationRunRepository applicationRuns;
    private final ApplicationRunEventRepository applicationRunEvents;
    private final SubscriptionRepository subscriptions;

    public AccountExportService(ObjectMapper objectMapper,
                                ResumeRepository resumes,
                                TrackedJobRepository trackedJobs,
                                TrackedJobEventRepository trackedJobEvents,
                                SourcedJobMatchRepository sourcedJobMatches,
                                SourcedJobRepository sourcedJobs,
                                ApplicationProfileRepository applicationProfiles,
                                ApplicationTaskRepository applicationTasks,
                                ApplicationRunRepository applicationRuns,
                                ApplicationRunEventRepository applicationRunEvents,
                                SubscriptionRepository subscriptions) {
        this.objectMapper = objectMapper;
        this.resumes = resumes;
        this.trackedJobs = trackedJobs;
        this.trackedJobEvents = trackedJobEvents;
        this.sourcedJobMatches = sourcedJobMatches;
        this.sourcedJobs = sourcedJobs;
        this.applicationProfiles = applicationProfiles;
        this.applicationTasks = applicationTasks;
        this.applicationRuns = applicationRuns;
        this.applicationRunEvents = applicationRunEvents;
        this.subscriptions = subscriptions;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> export(User user) {
        Long userId = user.getId();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("format", "pelagic-account-export");
        body.put("version", 1);
        body.put("exportedAt", LocalDateTime.now());
        body.put("account", account(user));
        body.put("resumes", resumeRows(userId));
        body.put("trackedJobs", trackedJobRows(userId));
        body.put("sourcingDecisions", sourcingDecisionRows(userId));
        body.put("applicationProfile", applicationProfile(userId));
        body.put("automationTasks", automationTaskRows(userId));
        body.put("applicationRuns", applicationRunRows(userId));
        body.put("subscription", subscription(userId));
        body.put("consentedCorpus", corpusNote());
        return body;
    }

    private Map<String, Object> account(User user) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", user.getId());
        row.put("email", user.getEmail());
        row.put("name", user.getName());
        row.put("provider", user.getProvider());
        row.put("emailVerified", user.isEmailVerified());
        row.put("createdAt", user.getCreatedAt());
        row.put("lastLoginAt", user.getLastLoginAt());
        row.put("termsVersion", user.getTermsVersion());
        row.put("termsAcceptedAt", user.getTermsAcceptedAt());
        return row;
    }

    private List<Map<String, Object>> resumeRows(Long userId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Resume resume : resumes.findByUserIdOrderByCreatedAtDescIdDesc(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", resume.getId());
            row.put("name", resume.getName());
            row.put("content", resume.getContent());
            row.put("contentHash", resume.getContentHash());
            row.put("createdAt", resume.getCreatedAt());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> trackedJobRows(Long userId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TrackedJob job : trackedJobs.findByUserIdOrderByUpdatedAtDescIdDesc(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", job.getId());
            row.put("jobTitle", job.getJobTitle());
            row.put("company", job.getCompany());
            row.put("location", job.getLocation());
            row.put("jobUrl", job.getJobUrl());
            row.put("source", job.getSource());
            row.put("jobDescription", job.getJobDescription());
            row.put("resumeName", job.getResumeName());
            row.put("overall", job.getOverall());
            row.put("confidence", job.getConfidence());
            row.put("verdict", job.getVerdict());
            row.put("status", job.getStatus());
            row.put("appliedAt", job.getAppliedAt());
            row.put("notes", job.getNotes());
            row.put("report", jsonOrText(job.getReportJson()));
            row.put("createdAt", job.getCreatedAt());
            row.put("updatedAt", job.getUpdatedAt());
            row.put("events", trackedJobEventRows(job.getId()));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> trackedJobEventRows(Long trackedJobId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TrackedJobEvent event : trackedJobEvents
            .findByTrackedJobIdOrderByCreatedAtAscIdAsc(trackedJobId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", event.getKind());
            row.put("fromStatus", event.getFromStatus());
            row.put("toStatus", event.getToStatus());
            row.put("note", event.getNote());
            row.put("createdAt", event.getCreatedAt());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> sourcingDecisionRows(Long userId) {
        List<SourcedJobMatch> matches =
            sourcedJobMatches.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        Map<Long, SourcedJob> postings = new HashMap<>();
        if (!matches.isEmpty()) {
            List<Long> ids = matches.stream().map(SourcedJobMatch::getSourcedJobId).distinct().toList();
            for (SourcedJob posting : sourcedJobs.findAllById(ids)) {
                postings.put(posting.getId(), posting);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (SourcedJobMatch match : matches) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("status", match.getStatus());
            row.put("overall", match.getOverall());
            row.put("reason", match.getReason());
            row.put("trackedJobId", match.getTrackedJobId());
            row.put("createdAt", match.getCreatedAt());

            SourcedJob posting = postings.get(match.getSourcedJobId());
            if (posting != null) {
                Map<String, Object> job = new LinkedHashMap<>();
                job.put("provider", posting.getProvider());
                job.put("company", posting.getCompany());
                job.put("title", posting.getTitle());
                job.put("location", posting.getLocation());
                job.put("jobUrl", posting.getJobUrl());
                job.put("postedAt", posting.getPostedAt());
                row.put("posting", job);
            }
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> applicationProfile(Long userId) {
        ApplicationProfile profile = applicationProfiles.findByUserId(userId).orElse(null);
        if (profile == null) {
            return null;
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("firstName", profile.getFirstName());
        row.put("lastName", profile.getLastName());
        row.put("phone", profile.getPhone());
        row.put("location", profile.getLocation());
        row.put("linkedinUrl", profile.getLinkedinUrl());
        row.put("githubUrl", profile.getGithubUrl());
        row.put("websiteUrl", profile.getWebsiteUrl());
        row.put("workAuthorized", profile.getWorkAuthorized());
        row.put("requiresSponsorship", profile.getRequiresSponsorship());
        row.put("salaryExpectation", profile.getSalaryExpectation());
        row.put("noticePeriod", profile.getNoticePeriod());
        row.put("heardAboutUs", profile.getHeardAboutUs());
        row.put("createdAt", profile.getCreatedAt());
        row.put("updatedAt", profile.getUpdatedAt());
        return row;
    }

    private List<Map<String, Object>> automationTaskRows(Long userId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ApplicationTask task : applicationTasks.findByUserIdOrderByCreatedAtDescIdDesc(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", task.getId());
            row.put("trackedJobId", task.getTrackedJobId());
            row.put("runId", task.getRunId());
            row.put("channel", task.getChannel());
            row.put("state", task.getState());
            row.put("attempts", task.getAttempts());
            row.put("lastError", task.getLastError());
            row.put("createdAt", task.getCreatedAt());
            row.put("updatedAt", task.getUpdatedAt());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> applicationRunRows(Long userId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ApplicationRun run : applicationRuns.findByUserIdOrderByCreatedAtDescIdDesc(userId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", run.getId());
            row.put("trackedJobId", run.getTrackedJobId());
            row.put("resumeId", run.getResumeId());
            row.put("channel", run.getChannel());
            row.put("state", run.getState());
            row.put("attempt", run.getAttempt());
            row.put("packetHash", run.getPacketHash());
            row.put("packet", jsonOrText(run.getPacketJson()));
            row.put("failureReason", run.getFailureReason());
            row.put("createdAt", run.getCreatedAt());
            row.put("confirmedAt", run.getConfirmedAt());
            row.put("submittedAt", run.getSubmittedAt());
            row.put("events", applicationRunEventRows(run.getId()));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> applicationRunEventRows(Long runId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ApplicationRunEvent event : applicationRunEvents
            .findByRunIdOrderByCreatedAtAscIdAsc(runId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", event.getKind());
            row.put("fromState", event.getFromState());
            row.put("toState", event.getToState());
            row.put("detail", event.getDetail());
            row.put("createdAt", event.getCreatedAt());
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> subscription(Long userId) {
        Subscription subscription = subscriptions.findByUserId(userId).orElse(null);
        if (subscription == null) {
            return null;
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("plan", subscription.getPlan());
        row.put("status", subscription.getStatus());
        row.put("automationEnabled", subscription.isAutomationEnabled());
        row.put("requireApproval", subscription.isRequireApproval());
        row.put("cancelAtPeriodEnd", subscription.isCancelAtPeriodEnd());
        row.put("billingPeriodEnd", subscription.getBillingPeriodEnd());
        row.put("createdAt", subscription.getCreatedAt());
        row.put("updatedAt", subscription.getUpdatedAt());
        return row;
    }

    /**
     * The consented corpus is not part of this document. The resume samples are
     * encrypted with a key held by the operator, and the keyword observations
     * and suggestion feedback are de-identified research rows rather than
     * account records. Saying so is better than silently omitting them, and the
     * deletion path does remove every file whose name carries the account hash.
     */
    private Map<String, Object> corpusNote() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("included", false);
        row.put("note",
            "Consented resume samples are stored encrypted and are not included in this "
                + "export. De-identified keyword observations and suggestion feedback are "
                + "also omitted. All of them are removed when the account is deleted.");
        return row;
    }

    /** Report and packet columns hold JSON; return it as JSON, not a quoted string. */
    private Object jsonOrText(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            return raw;
        }
    }
}
