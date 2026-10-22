package com.jobagentic.model;

/**
 * How an application is submitted.
 *
 * <p>One channel today: the customer-present extension. The agent fills the
 * real form in the customer's own signed-in browser, the customer clears any
 * CAPTCHA, and the customer makes the final click. That is a deliberate choice,
 * not a stage to skip on the way to server-side automation: it needs no stored
 * job-board password, defeats no CAPTCHA, and puts the submission where the
 * legal representation actually belongs.
 *
 * <p>The column exists now so that adding a second channel is a new value and an
 * adapter, not a migration of every stored run.
 */
public enum ApplicationChannel {
    EXTENSION
}
