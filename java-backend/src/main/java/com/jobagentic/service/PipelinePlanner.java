package com.jobagentic.service;

import com.jobagentic.dto.PipelinePlan;
import com.jobagentic.dto.PipelinePlanItem;
import com.jobagentic.model.PipelineAction;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.TrackedJobStatus;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What to do about each role being pursued, and when.
 *
 * <p>A pure function of the rows and the clock: no database, no model, no Spring.
 * That is the point. "When should I chase this?" has a right answer that can be
 * written down, tested and argued with, and a language model asked the same
 * question would give a slightly different one every time — which is exactly
 * what a person cannot plan around. The model, when it appears later in this
 * pipeline, will write the words of a follow-up; it will not decide that a
 * follow-up is owed.
 *
 * <p>The rules are deliberately blunt and deliberately few:
 *
 * <ul>
 *   <li>A saved role that was never scored gets scored.</li>
 *   <li>A scored role that was never applied to becomes a decision after
 *       {@value #QUALIFY_AFTER_DAYS} days.</li>
 *   <li>An application nobody answered is followed up once after
 *       {@value #FOLLOW_UP_AFTER_DAYS} days, once more after
 *       {@value #FINAL_FOLLOW_UP_AFTER_DAYS}, and then dropped.</li>
 *   <li>An interview gets preparation; an offer gets an answer.</li>
 *   <li>A rejected or archived role gets nothing.</li>
 * </ul>
 *
 * <p>The follow-up cap falls out of the arithmetic rather than out of a stored
 * count: the dates are derived from the day the application went out, so there
 * is no way to schedule a third, and no chance of two in a row being asked for
 * on the same day. That is also why nothing here needs to record that a
 * follow-up was sent — the plan cannot nag, because it ran out of things to say.
 *
 * <p>Nothing here writes. The plan is advice, and acting on it is a separate,
 * deliberate step.
 */
public final class PipelinePlanner {

    /** How long a scored-but-untouched role is worth keeping on the list. */
    public static final int QUALIFY_AFTER_DAYS = 3;

    /** How long a silence has to run before chasing it is reasonable. */
    public static final int FOLLOW_UP_AFTER_DAYS = 7;

    /** When the second and last nudge is owed. */
    public static final int FINAL_FOLLOW_UP_AFTER_DAYS = 14;

    /**
     * After this, the planner stops asking. Two follow-ups and no answer is
     * itself an answer, and a role that keeps appearing forever is a role the
     * user learns to ignore. The row stays in the tracker; only the nagging
     * stops, and moving the role on or archiving it is what ends it for good.
     */
    public static final int STOP_AFTER_DAYS = 21;

    private PipelinePlanner() {
    }

    /**
     * The plan for these roles as of {@code now}.
     *
     * <p>{@code now} is a parameter rather than a call to the clock so that a
     * test can describe a Tuesday in three weeks and get the same answer every
     * time it asks.
     */
    public static PipelinePlan plan(List<TrackedJob> jobs, LocalDateTime now) {
        List<Entry> entries = new ArrayList<>();
        for (TrackedJob job : jobs) {
            Entry entry = entryFor(job, now);
            if (entry != null) {
                entries.add(entry);
            }
        }

        // Due first, then the heads-up, and the id only to keep the order stable
        // for two roles that fall due at the same moment.
        entries.sort(Comparator.comparing(Entry::dueAt).thenComparing(Entry::id));

        List<PipelinePlanItem> items = entries.stream().map(entry -> toItem(entry, now)).toList();
        long due = entries.stream().filter(entry -> !entry.dueAt().isAfter(now)).count();

        return PipelinePlan.builder()
            .generatedAt(now.toString())
            .dueCount((int) due)
            .items(items)
            .build();
    }

    /**
     * What this one role needs, or null if it needs nothing.
     *
     * <p>The switch names every status without a default, so losing one in a
     * later edit is a compile error rather than a role that silently vanishes
     * from the plan.
     */
    private static Entry entryFor(TrackedJob job, LocalDateTime now) {
        TrackedJobStatus status = TrackedJobStatus.parse(job.getStatus()).orElse(TrackedJobStatus.SAVED);

        return switch (status) {
            case SAVED -> savedEntry(job, now);
            case APPLIED -> appliedEntry(job, now);
            case INTERVIEWING -> entry(job, PipelineAction.PREPARE, lastMoved(job, now),
                "Interviewing. Go in prepared.");
            case OFFER -> entry(job, PipelineAction.DECIDE, lastMoved(job, now),
                "An offer is waiting on your answer.");
            case REJECTED, ARCHIVED -> null;
        };
    }

    private static Entry savedEntry(TrackedJob job, LocalDateTime now) {
        if (job.getReportJson() == null || job.getReportJson().isBlank()) {
            return entry(job, PipelineAction.SCORE, lastMoved(job, now), "Saved, and not scored yet.");
        }
        LocalDateTime scored = lastMoved(job, now);
        return entry(job, PipelineAction.QUALIFY, scored.plusDays(QUALIFY_AFTER_DAYS),
            "Scored " + ago(scored, now) + ", and not applied to yet.");
    }

    private static Entry appliedEntry(TrackedJob job, LocalDateTime now) {
        // Normally stamped when the role moved into APPLIED. The fallback is for
        // rows saved before that column existed, or written by hand: an
        // application with no date is still an application, so it is treated as
        // having been sent when the row last moved rather than dropped.
        LocalDateTime applied = job.getAppliedAt() != null ? job.getAppliedAt() : lastMoved(job, now);
        long waiting = ChronoUnit.DAYS.between(applied, now);

        if (waiting >= STOP_AFTER_DAYS) {
            return null;
        }
        if (waiting >= FINAL_FOLLOW_UP_AFTER_DAYS) {
            return entry(job, PipelineAction.FOLLOW_UP_FINAL, applied.plusDays(FINAL_FOLLOW_UP_AFTER_DAYS),
                "Applied " + ago(applied, now) + ". One last follow-up, then let it go.");
        }
        return entry(job, PipelineAction.FOLLOW_UP, applied.plusDays(FOLLOW_UP_AFTER_DAYS),
            "Applied " + ago(applied, now) + ", and no reply yet.");
    }

    /**
     * When a role last moved, falling back to when it was created and finally to
     * now — a row with no dates at all should produce a plan, not an exception.
     */
    private static LocalDateTime lastMoved(TrackedJob job, LocalDateTime now) {
        if (job.getUpdatedAt() != null) {
            return job.getUpdatedAt();
        }
        if (job.getCreatedAt() != null) {
            return job.getCreatedAt();
        }
        return now;
    }

    /** "today", "1 day ago", "9 days ago" — the number a person actually reads. */
    private static String ago(LocalDateTime moment, LocalDateTime now) {
        long days = ChronoUnit.DAYS.between(moment, now);
        if (days <= 0) {
            return "today";
        }
        return days == 1 ? "1 day ago" : days + " days ago";
    }

    private static Entry entry(TrackedJob job, PipelineAction action, LocalDateTime dueAt, String reason) {
        return new Entry(job.getId(), job.getJobTitle(), job.getCompany(), job.getStatus(), action, dueAt, reason);
    }

    private static PipelinePlanItem toItem(Entry entry, LocalDateTime now) {
        return PipelinePlanItem.builder()
            .id(entry.id())
            .jobTitle(entry.jobTitle())
            .company(entry.company())
            .status(entry.status())
            .action(entry.action().name())
            .dueAt(entry.dueAt().toString())
            .overdue(entry.dueAt().isBefore(now))
            .reason(entry.reason())
            .build();
    }

    /** A decision about one role, before it is worded for the response. */
    private record Entry(Long id, String jobTitle, String company, String status,
                         PipelineAction action, LocalDateTime dueAt, String reason) {
    }
}
