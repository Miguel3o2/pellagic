package com.jobagentic.service;

import com.jobagentic.dto.ApplicationRunDetailResponse;
import com.jobagentic.dto.ApplicationRunResponse;
import com.jobagentic.dto.ApplicationTaskResponse;
import com.jobagentic.dto.AutomationTaskDetailResponse;
import com.jobagentic.exception.ConflictException;
import com.jobagentic.model.ApplicationAnswer;
import com.jobagentic.model.ApplicationChannel;
import com.jobagentic.model.ApplicationPacket;
import com.jobagentic.model.ApplicationState;
import com.jobagentic.model.ApplicationTask;
import com.jobagentic.model.ApplicationTaskState;
import com.jobagentic.model.ApplicationUsage;
import com.jobagentic.model.Subscription;
import com.jobagentic.model.SubscriptionStatus;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.repository.ApplicationTaskRepository;
import com.jobagentic.repository.ApplicationUsageRepository;
import com.jobagentic.repository.SubscriptionRepository;
import com.jobagentic.repository.TrackedJobRepository;
import com.jobagentic.service.SubscriptionService.Entitlement;
import com.jobagentic.util.Timestamps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The automation engine: budget, prepare, queue, and record.
 *
 * <p>It does not submit. The server freezes and authorises a packet under the
 * customer's standing instruction, then a browser claims the task and sends the
 * real form. That division is deliberate: the browser is the only place that
 * has the customer's signed-in session, their IP, and a human available when a
 * form asks something the agent must not guess. It is also what keeps an
 * allowance of hundreds of applications from becoming hundreds of account bans.
 *
 * <p>A sweep is bounded four ways: the monthly allowance, a daily ceiling, a
 * per-tick cap, and one attempt per role for ever. A role is considered at most
 * once; if it was skipped for a reason, the reason is kept so the next sweep
 * explains itself instead of asking again.
 *
 * <p>Quota is consumed only by {@link #submitted}. A failed or blocked attempt
 * costs nothing, because the customer did not receive an application. The
 * ledger row is written in the same transaction as the run's SUBMITTED state,
 * so a submission and its cost cannot disagree.
 */
@Service
public class AutomationService {

    private static final Logger logger = LoggerFactory.getLogger(AutomationService.class);

    private final SubscriptionRepository subscriptions;
    private final SubscriptionService subscriptionService;
    private final ApplicationTaskRepository tasks;
    private final ApplicationUsageRepository usage;
    private final TrackedJobRepository trackedJobs;
    private final ResumeService resumes;
    private final ApplicationService applications;
    private final TransactionTemplate transactions;

    @Value("${app.automation.min-overall:70}")
    private int minOverall;

    @Value("${app.automation.lease-minutes:10}")
    private int leaseMinutes;

    @Value("${app.automation.max-per-tick:50}")
    private int maxPerTick;

    @Value("${app.automation.max-claims:3}")
    private int maxClaims;

    public AutomationService(SubscriptionRepository subscriptions,
                             SubscriptionService subscriptionService,
                             ApplicationTaskRepository tasks,
                             ApplicationUsageRepository usage,
                             TrackedJobRepository trackedJobs,
                             ResumeService resumes,
                             ApplicationService applications,
                             PlatformTransactionManager transactionManager) {
        this.subscriptions = subscriptions;
        this.subscriptionService = subscriptionService;
        this.tasks = tasks;
        this.usage = usage;
        this.trackedJobs = trackedJobs;
        this.resumes = resumes;
        this.applications = applications;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * One pass: expire abandoned claims, then prepare work for every account
     * that is paying, authorised, and has room.
     *
     * <p>Deliberately not one transaction. Each candidate is prepared in its own,
     * because a role the agent cannot use is an ordinary answer, not a failure of
     * the pass. A shared transaction would be marked rollback-only by the
     * {@link ConflictException} that answer raises, and one unusable role would
     * silently discard every task queued beside it.
     *
     * @return how many new tasks were queued
     */
    public int sweep() {
        transactions.executeWithoutResult(status -> expireLeases());
        int created = 0;

        for (Subscription subscription : subscriptions.findByStatusAndAutomationEnabledTrue(
            SubscriptionStatus.ACTIVE.name())) {
            if (created >= maxPerTick) {
                break;
            }
            Optional<Entitlement> found = subscriptionService.entitlement(subscription.getUserId());
            if (found.isEmpty()) {
                continue;
            }
            Entitlement entitlement = found.get();
            if (!entitlement.canSpend()) {
                continue;
            }
            if (!resumes.hasAny(subscription.getUserId())) {
                // Nothing to apply with. Checking once per account keeps the
                // sweep from writing a skipped task for every role it cannot use.
                continue;
            }

            int room = Math.min(entitlement.room(), maxPerTick - created);
            if (room <= 0) {
                continue;
            }

            List<TrackedJob> candidates = trackedJobs.findAutomationCandidates(
                subscription.getUserId(), minOverall, PageRequest.of(0, room));

            for (TrackedJob job : candidates) {
                if (created >= maxPerTick) {
                    break;
                }
                try {
                    Boolean queued = transactions.execute(status ->
                        queueOne(subscription.getUserId(), job.getId(), subscription.isRequireApproval()));
                    if (Boolean.TRUE.equals(queued)) {
                        created++;
                    }
                } catch (ConflictException e) {
                    // The role will not be applied to automatically, and the
                    // reason is worth keeping: the customer sees why, and the
                    // candidate query will not offer it again. This is a fresh
                    // transaction, because the failed one is unusable.
                    transactions.executeWithoutResult(status ->
                        markSkipped(subscription.getUserId(), job.getId(), e.getMessage()));
                }
            }
        }

        if (created > 0) {
            logger.info("Automation queued {} application task(s).", created);
        }
        return created;
    }

    /**
     * Prepares, authorises and queues one role. Must run inside a transaction:
     * the run, its confirmation and its task are one unit, so a browser can
     * never claim a packet that was not authorised.
     *
     * @return true when a task was queued, false when there was already work
     */
    private boolean queueOne(Long userId, Long trackedJobId, boolean requireApproval) {
        Optional<ApplicationService.Prepared> prepared = applications.prepare(userId, trackedJobId);
        if (prepared.isEmpty() || !prepared.get().created()) {
            // An open application already exists for this role. It is the
            // customer's, not the agent's, so leave it alone.
            return false;
        }

        ApplicationRunDetailResponse detail = prepared.get().run();
        ApplicationRunResponse run = detail.getRun();
        applications.confirm(userId, run.getId(), run.getPacketHash());

        tasks.save(ApplicationTask.builder()
            .userId(userId)
            .trackedJobId(trackedJobId)
            .runId(run.getId())
            .channel(ApplicationChannel.EXTENSION.name())
            .state(requireApproval
                ? ApplicationTaskState.PENDING_APPROVAL.name()
                : ApplicationTaskState.QUEUED.name())
            .attempts(0)
            .build());
        return true;
    }

    /** Claims the oldest waiting task for this account. */
    @Transactional
    public Optional<AutomationTaskDetailResponse> claim(Long userId) {
        requireAutomation(userId);

        List<ApplicationTask> queued = tasks.findByUserIdAndStateOrderByCreatedAtAscIdAsc(
            userId, ApplicationTaskState.QUEUED.name());
        if (queued.isEmpty()) {
            return Optional.empty();
        }

        ApplicationTask task = queued.get(0);
        ApplicationRunDetailResponse application = task.getRunId() == null
            ? null
            : applications.find(userId, task.getRunId()).orElse(null);
        if (application == null) {
            task.setState(ApplicationTaskState.BLOCKED.name());
            task.setLastError("The application behind this task no longer exists.");
            task.setLeaseUntil(null);
            tasks.save(task);
            return Optional.empty();
        }

        task.setState(ApplicationTaskState.CLAIMED.name());
        task.setAttempts(task.getAttempts() + 1);
        task.setLeaseUntil(Timestamps.now().plusMinutes(leaseMinutes));
        ApplicationTask saved = tasks.save(task);
        return Optional.of(new AutomationTaskDetailResponse(toResponse(saved), application));
    }

    /**
     * A packet as the review drawer shows it. Reading a task does not claim it
     * or move its state, so a person can inspect a queued packet without taking
     * it away from the browser.
     */
    @Transactional(readOnly = true)
    public Optional<AutomationTaskDetailResponse> detail(Long userId, Long taskId) {
        return tasks.findByIdAndUserId(taskId, userId).map(task -> {
            ApplicationRunDetailResponse application = task.getRunId() == null
                ? null
                : applications.find(userId, task.getRunId()).orElse(null);
            return new AutomationTaskDetailResponse(toResponse(task), application);
        });
    }

    /**
     * Releases a packet that was frozen under the review gate. This is the only
     * transition from PENDING_APPROVAL to QUEUED, and it is idempotent for a
     * task that has already been released.
     */
    @Transactional
    public Optional<ApplicationTaskResponse> approve(Long userId, Long taskId) {
        return approve(userId, taskId, List.of());
    }

    /**
     * Releases a reviewed packet to the browser.
     *
     * <p>{@code confirmedAnswers} names the sensitive or legal entries the
     * customer confirmed in the drawer. The packet is re-frozen first, so the
     * run's hash covers the confirmed version. A sensitive or legal answer that
     * is still unconfirmed refuses the approval; the model cannot confirm one,
     * and neither can an empty request body.
     */
    @Transactional
    public Optional<ApplicationTaskResponse> approve(
        Long userId,
        Long taskId,
        List<Integer> confirmedAnswers
    ) {
        ApplicationTask task = tasks.findByIdAndUserId(taskId, userId).orElse(null);
        if (task == null) {
            return Optional.empty();
        }

        ApplicationTaskState state = stateOf(task);
        if (state == ApplicationTaskState.QUEUED) {
            return Optional.of(toResponse(task));
        }
        if (state != ApplicationTaskState.PENDING_APPROVAL) {
            throw new ConflictException("This task is " + state + ". It is not waiting for approval.");
        }
        if (task.getRunId() == null) {
            throw new ConflictException("The packet behind this task no longer exists.");
        }

        ApplicationRunDetailResponse application = applications.find(userId, task.getRunId())
            .orElseThrow(() -> new ConflictException("The packet behind this task no longer exists."));
        if (confirmedAnswers != null && !confirmedAnswers.isEmpty()) {
            application = applications.confirmAnswers(userId, task.getRunId(), confirmedAnswers)
                .orElseThrow(() -> new ConflictException("The packet behind this task no longer exists."));
        }
        if (hasUnconfirmedSensitiveOrLegal(application.getPacket())) {
            throw new ConflictException(
                "Confirm each sensitive or legal answer in the packet before approving it.");
        }

        task.setState(ApplicationTaskState.QUEUED.name());
        task.setLastError(null);
        return Optional.of(toResponse(tasks.save(task)));
    }

    private static boolean hasUnconfirmedSensitiveOrLegal(ApplicationPacket packet) {
        if (packet == null || packet.answers() == null) {
            return false;
        }
        for (ApplicationAnswer answer : packet.answers()) {
            if (answer == null) {
                continue;
            }
            boolean sensitiveOrLegal = "SENSITIVE".equals(answer.questionKind())
                || "LEGAL_ATTESTATION".equals(answer.questionKind());
            if (sensitiveOrLegal && !answer.explicitlyConfirmed()) {
                return true;
            }
        }
        return false;
    }

    /**
     * A person declines a packet from the review drawer. A queued or pending
     * run is failed first, so the application cannot be sent by a browser that
     * already has the old task in hand. A claimed task is refused: the browser
     * is mid-form, and changing the record underneath it would make the report
     * untrue.
     */
    @Transactional
    public Optional<ApplicationTaskResponse> skipTask(Long userId, Long taskId, String reason) {
        ApplicationTask task = tasks.findByIdAndUserId(taskId, userId).orElse(null);
        if (task == null) {
            return Optional.empty();
        }

        ApplicationTaskState state = stateOf(task);
        if (state == ApplicationTaskState.SKIPPED) {
            return Optional.of(toResponse(task));
        }
        if (state == ApplicationTaskState.SUBMITTED) {
            throw new ConflictException("This application was already submitted.");
        }
        if (state == ApplicationTaskState.CLAIMED) {
            throw new ConflictException("A browser is holding this task. Wait for it to finish or expire.");
        }

        String detail = trim(reason == null || reason.isBlank()
            ? "Skipped from the review queue."
            : reason);
        if (task.getRunId() != null) {
            failRunQuietly(userId, task.getRunId(), detail);
        }
        task.setState(ApplicationTaskState.SKIPPED.name());
        task.setLeaseUntil(null);
        task.setLastError(detail);
        return Optional.of(toResponse(tasks.save(task)));
    }

    /**
     * The browser reports the real form was submitted. This is the only path
     * that consumes quota, and reporting the same task twice consumes it once.
     */
    @Transactional
    public Optional<ApplicationTaskResponse> submitted(Long userId, Long taskId) {
        ApplicationTask task = tasks.findByIdAndUserId(taskId, userId).orElse(null);
        if (task == null) {
            return Optional.empty();
        }

        ApplicationTaskState state = stateOf(task);
        if (state == ApplicationTaskState.SUBMITTED) {
            return Optional.of(toResponse(task));
        }
        if (state != ApplicationTaskState.QUEUED && state != ApplicationTaskState.CLAIMED) {
            throw new ConflictException("This task is " + state + ". It cannot be reported submitted.");
        }
        if (task.getRunId() == null) {
            throw new ConflictException("This task has no application behind it.");
        }

        applications.markSubmitted(userId, task.getRunId());
        task.setState(ApplicationTaskState.SUBMITTED.name());
        task.setLeaseUntil(null);
        task.setLastError(null);
        ApplicationTask saved = tasks.save(task);

        if (!usage.existsByTaskId(taskId)) {
            usage.save(ApplicationUsage.builder()
                .userId(userId)
                .taskId(taskId)
                .runId(task.getRunId())
                .build());
        }
        return Optional.of(toResponse(saved));
    }

    /** The browser could not send it. The attempt is recorded and costs nothing. */
    @Transactional
    public Optional<ApplicationTaskResponse> failed(Long userId, Long taskId, String reason) {
        return finish(userId, taskId, ApplicationTaskState.FAILED, reason);
    }

    /** The form could not be completed — a CAPTCHA, or a question without an answer. */
    @Transactional
    public Optional<ApplicationTaskResponse> blocked(Long userId, Long taskId, String reason) {
        return finish(userId, taskId, ApplicationTaskState.BLOCKED, reason);
    }

    @Transactional(readOnly = true)
    public List<ApplicationTaskResponse> list(Long userId) {
        List<ApplicationTask> rows = tasks.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> jobIds = rows.stream()
            .map(ApplicationTask::getTrackedJobId)
            .filter(id -> id != null)
            .distinct()
            .toList();
        Map<Long, TrackedJob> byId = trackedJobs.findAllById(jobIds).stream()
            .collect(Collectors.toMap(TrackedJob::getId, job -> job));
        return rows.stream()
            .map(task -> toResponse(task, byId.get(task.getTrackedJobId())))
            .toList();
    }

    private Optional<ApplicationTaskResponse> finish(Long userId, Long taskId,
                                                     ApplicationTaskState outcome, String reason) {
        ApplicationTask task = tasks.findByIdAndUserId(taskId, userId).orElse(null);
        if (task == null) {
            return Optional.empty();
        }

        ApplicationTaskState state = stateOf(task);
        if (state == ApplicationTaskState.SUBMITTED) {
            throw new ConflictException("This application was already submitted.");
        }
        if (state == ApplicationTaskState.FAILED || state == ApplicationTaskState.BLOCKED) {
            // A retried report of the same outcome is not a new event.
            return Optional.of(toResponse(task));
        }
        if (state == ApplicationTaskState.SKIPPED) {
            throw new ConflictException("This task was skipped; there is nothing to report.");
        }

        if (task.getRunId() != null) {
            failRunQuietly(userId, task.getRunId(), reason);
        }
        task.setState(outcome.name());
        task.setLeaseUntil(null);
        task.setLastError(trim(reason));
        return Optional.of(toResponse(tasks.save(task)));
    }

    /**
     * Puts abandoned claims back, or stops asking after too many. A browser that
     * closes mid-form must not hold a task for ever, and a task that keeps
     * coming back must not circle the queue indefinitely.
     */
    private void expireLeases() {
        for (ApplicationTask task : tasks.findByStateAndLeaseUntilBefore(
            ApplicationTaskState.CLAIMED.name(), Timestamps.now())) {
            if (task.getAttempts() >= maxClaims) {
                task.setState(ApplicationTaskState.BLOCKED.name());
                task.setLeaseUntil(null);
                task.setLastError("The browser did not report back after " + task.getAttempts() + " claims.");
                tasks.save(task);
                if (task.getRunId() != null) {
                    failRunQuietly(task.getUserId(), task.getRunId(),
                        "The browser did not report back.");
                }
                logger.warn("Automation task {} blocked after {} claims.", task.getId(), task.getAttempts());
            } else {
                task.setState(ApplicationTaskState.QUEUED.name());
                task.setLeaseUntil(null);
                tasks.save(task);
            }
        }
    }

    /** Fails the run only if it is still waiting to be sent. */
    private void failRunQuietly(Long userId, Long runId, String reason) {
        Optional<ApplicationRunDetailResponse> run = applications.find(userId, runId);
        if (run.isPresent() && ApplicationState.CONFIRMED.name().equals(run.get().getRun().getState())) {
            applications.markFailed(userId, runId, reason);
        }
    }

    private void markSkipped(Long userId, Long trackedJobId, String reason) {
        tasks.save(ApplicationTask.builder()
            .userId(userId)
            .trackedJobId(trackedJobId)
            .channel(ApplicationChannel.EXTENSION.name())
            .state(ApplicationTaskState.SKIPPED.name())
            .attempts(0)
            .lastError(trim(reason))
            .build());
    }

    private void requireAutomation(Long userId) {
        Entitlement entitlement = subscriptionService.entitlement(userId)
            .orElseThrow(() -> new ConflictException("Automation is not enabled for this account."));
        if (entitlement.status() != SubscriptionStatus.ACTIVE) {
            throw new ConflictException("This subscription is paused. Automation will not run.");
        }
        if (!entitlement.automationEnabled()) {
            throw new ConflictException("Automation is off for this account.");
        }
    }

    private static ApplicationTaskState stateOf(ApplicationTask task) {
        try {
            return ApplicationTaskState.valueOf(task.getState());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Unknown task state \"" + task.getState() + "\"", e);
        }
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }

    private ApplicationTaskResponse toResponse(ApplicationTask task) {
        TrackedJob job = task.getTrackedJobId() == null
            ? null
            : trackedJobs.findById(task.getTrackedJobId()).orElse(null);
        return toResponse(task, job);
    }

    private static ApplicationTaskResponse toResponse(ApplicationTask task, TrackedJob job) {
        return ApplicationTaskResponse.builder()
            .id(task.getId())
            .trackedJobId(task.getTrackedJobId())
            .jobTitle(job == null ? null : job.getJobTitle())
            .company(job == null ? null : job.getCompany())
            .jobUrl(job == null ? null : job.getJobUrl())
            .runId(task.getRunId())
            .channel(task.getChannel())
            .state(task.getState())
            .attempts(task.getAttempts())
            .lastError(task.getLastError())
            .leaseUntil(iso(task.getLeaseUntil()))
            .createdAt(iso(task.getCreatedAt()))
            .updatedAt(iso(task.getUpdatedAt()))
            .build();
    }

    private static String iso(LocalDateTime value) {
        return value == null ? null : value.toString();
    }
}
