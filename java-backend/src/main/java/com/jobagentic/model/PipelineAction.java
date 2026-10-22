package com.jobagentic.model;

/**
 * What the pipeline wants done about a role.
 *
 * <p>Names the <em>kind</em> of move, not the wording of it: the sentence shown
 * to the user travels beside this as the plan item's reason, so the same action
 * can read differently depending on how long it has been waiting without the
 * action itself changing identity.
 *
 * <p>There is deliberately no {@code NONE}. A role that needs nothing is left
 * out of the plan rather than listed with an action meaning "do nothing", so
 * every item the surface renders is something to actually do.
 *
 * <p>None of these act. Each one is a proposal the user carries out, which is
 * the same rule the resume editor follows: the product suggests, the person
 * decides.
 */
public enum PipelineAction {

    /** A saved role that has never been scored. */
    SCORE,

    /** A scored role that has not been applied to yet: apply, or let it go. */
    QUALIFY,

    /** Silence after applying. A first nudge is fair. */
    FOLLOW_UP,

    /** The nudge after that, and the last one the planner will ask for. */
    FOLLOW_UP_FINAL,

    /** An interview is coming: prepare for it. */
    PREPARE,

    /** An offer is on the table: answer it. */
    DECIDE
}
