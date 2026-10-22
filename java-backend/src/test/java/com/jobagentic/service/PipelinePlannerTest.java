package com.jobagentic.service;

import com.jobagentic.dto.PipelinePlan;
import com.jobagentic.dto.PipelinePlanItem;
import com.jobagentic.model.TrackedJob;
import com.jobagentic.model.TrackedJobStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The pipeline's rules.
 *
 * <p>Plain JUnit against a fixed clock on purpose: this decides when a person
 * should chase a job, so it has to give the same answer twice. Every test names a
 * moment and asserts what is owed at that moment.
 */
class PipelinePlannerTest {

    /** A Monday, so the arithmetic in each test reads as a number of days. */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 19, 12, 0);

    @Test
    void anUnscoredSavedRoleIsAskedToBeScored() {
        TrackedJob job = role(1, TrackedJobStatus.SAVED).build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("SCORE", item.getAction());
        assertTrue(item.isOverdue(), "a role saved weeks ago is owed now");
        assertEquals(job.getCreatedAt().toString(), item.getDueAt());
        assertEquals(1, PipelinePlanner.plan(List.of(job), NOW).getDueCount());
    }

    @Test
    void aBlankReportCountsAsUnscored() {
        TrackedJob job = role(1, TrackedJobStatus.SAVED).reportJson("   ").build();

        assertEquals("SCORE", only(PipelinePlanner.plan(List.of(job), NOW)).getAction());
    }

    @Test
    void aScoredRoleThatWasNeverAppliedToBecomesADecision() {
        TrackedJob job = role(1, TrackedJobStatus.SAVED)
            .reportJson("{\"overall\":88}")
            .updatedAt(NOW.minusDays(4))
            .build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("QUALIFY", item.getAction());
        assertEquals(NOW.minusDays(4).plusDays(3).toString(), item.getDueAt());
        assertTrue(item.isOverdue(), "four days of scoring and not applying is a decision owed");
        assertEquals("Scored 4 days ago, and not applied to yet.", item.getReason());
    }

    @Test
    void aFreshApplicationIsGivenAWeekBeforeItIsChased() {
        TrackedJob job = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(2)).build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("FOLLOW_UP", item.getAction());
        assertFalse(item.isOverdue(), "two days of silence is not yet worth a nudge");
        assertEquals(0, PipelinePlanner.plan(List.of(job), NOW).getDueCount());
        assertEquals(NOW.minusDays(2).plusDays(7).toString(), item.getDueAt());
        assertEquals("Applied 2 days ago, and no reply yet.", item.getReason());
    }

    @Test
    void aWeekOfSilenceIsAFollowUp() {
        TrackedJob job = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(9)).build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("FOLLOW_UP", item.getAction());
        assertTrue(item.isOverdue());
        assertEquals(NOW.minusDays(9).plusDays(7).toString(), item.getDueAt());
        assertEquals("Applied 9 days ago, and no reply yet.", item.getReason());
    }

    @Test
    void oneDayOfSilenceReadsAsOneDay() {
        TrackedJob job = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(1)).build();

        assertEquals("Applied 1 day ago, and no reply yet.",
            only(PipelinePlanner.plan(List.of(job), NOW)).getReason());
    }

    @Test
    void applyingTodayReadsAsToday() {
        TrackedJob job = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW).build();

        assertEquals("Applied today, and no reply yet.",
            only(PipelinePlanner.plan(List.of(job), NOW)).getReason());
    }

    @Test
    void twoWeeksOfSilenceIsTheLastFollowUp() {
        TrackedJob job = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(16)).build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("FOLLOW_UP_FINAL", item.getAction());
        assertTrue(item.isOverdue());
        assertEquals(NOW.minusDays(16).plusDays(14).toString(), item.getDueAt());
        assertEquals("Applied 16 days ago. One last follow-up, then let it go.", item.getReason());
    }

    /**
     * The cap that makes the plan safe to ignore for a week. Two follow-ups went
     * unanswered, which is an answer, so the planner stops asking — the role stays
     * in the tracker, and only the nagging ends.
     */
    @Test
    void thePlanStopsAskingAfterTheLastFollowUp() {
        TrackedJob quiet = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(25)).build();

        PipelinePlan plan = PipelinePlanner.plan(List.of(quiet), NOW);

        assertTrue(plan.getItems().isEmpty(), "a role must not be chased forever");
        assertEquals(0, plan.getDueCount());
    }

    @Test
    void twentyDaysIsStillTheLastFollowUpAndTwentyOneIsNot() {
        TrackedJob almost = role(1, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(20)).build();
        TrackedJob done = role(2, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(21)).build();

        assertEquals("FOLLOW_UP_FINAL", only(PipelinePlanner.plan(List.of(almost), NOW)).getAction());
        assertTrue(PipelinePlanner.plan(List.of(done), NOW).getItems().isEmpty());
    }

    @Test
    void interviewingAsksForPreparation() {
        TrackedJob job = role(1, TrackedJobStatus.INTERVIEWING).appliedAt(NOW.minusDays(9)).build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("PREPARE", item.getAction());
        assertEquals("Interviewing. Go in prepared.", item.getReason());
    }

    /**
     * An interview outranks the silence: once a role has moved on, the follow-up
     * it would otherwise have earned is no longer the thing to do.
     */
    @Test
    void movingOnEndsTheFollowUp() {
        TrackedJob job = role(1, TrackedJobStatus.INTERVIEWING).appliedAt(NOW.minusDays(30)).build();

        PipelinePlan plan = PipelinePlanner.plan(List.of(job), NOW);

        assertEquals(1, plan.getItems().size());
        assertEquals("PREPARE", only(plan).getAction());
    }

    @Test
    void anOfferAsksForADecision() {
        TrackedJob job = role(1, TrackedJobStatus.OFFER).updatedAt(NOW.minusDays(2)).build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("DECIDE", item.getAction());
        assertTrue(item.isOverdue());
        assertEquals("An offer is waiting on your answer.", item.getReason());
    }

    @Test
    void finishedRolesLeaveThePlan() {
        TrackedJob rejected = role(1, TrackedJobStatus.REJECTED).build();
        TrackedJob archived = role(2, TrackedJobStatus.ARCHIVED).build();

        assertTrue(PipelinePlanner.plan(List.of(rejected, archived), NOW).getItems().isEmpty());
    }

    @Test
    void anApplicationWithNoDateStillGetsAPlan() {
        TrackedJob job = role(1, TrackedJobStatus.APPLIED)
            .createdAt(null)
            .updatedAt(null)
            .build();

        PipelinePlanItem item = only(PipelinePlanner.plan(List.of(job), NOW));

        assertEquals("FOLLOW_UP", item.getAction());
        assertEquals(NOW.plusDays(7).toString(), item.getDueAt(), "an undated application waits from now");
    }

    @Test
    void thePlanIsOrderedByWhenItIsDue() {
        TrackedJob longOverdue = role(1, TrackedJobStatus.SAVED).build();
        TrackedJob overdue = role(2, TrackedJobStatus.APPLIED).appliedAt(NOW.minusDays(9)).build();
        TrackedJob dueToday = role(3, TrackedJobStatus.OFFER).updatedAt(NOW).build();
        TrackedJob upcoming = role(4, TrackedJobStatus.SAVED)
            .reportJson("{\"overall\":88}")
            .updatedAt(NOW.minusDays(1))
            .build();

        PipelinePlan plan = PipelinePlanner.plan(List.of(upcoming, dueToday, overdue, longOverdue), NOW);

        assertEquals(List.of(1L, 2L, 3L, 4L), plan.getItems().stream().map(PipelinePlanItem::getId).toList());
        assertEquals(3, plan.getDueCount(), "the heads-up for later in the week is not counted as owed");
        assertEquals(NOW.toString(), plan.getGeneratedAt());
    }

    @Test
    void anEmptyPipelineHasNothingToDo() {
        PipelinePlan plan = PipelinePlanner.plan(List.of(), NOW);

        assertTrue(plan.getItems().isEmpty());
        assertEquals(0, plan.getDueCount());
    }

    /** A role that looks like one saved a month ago and untouched since. */
    private static TrackedJob.TrackedJobBuilder role(long id, TrackedJobStatus status) {
        return TrackedJob.builder()
            .id(id)
            .jobTitle("Staff Engineer")
            .company("Atlas Search")
            .status(status.name())
            .createdAt(NOW.minusDays(30))
            .updatedAt(NOW.minusDays(30));
    }

    private static PipelinePlanItem only(PipelinePlan plan) {
        assertEquals(1, plan.getItems().size(), "expected exactly one thing to do");
        return plan.getItems().get(0);
    }
}
