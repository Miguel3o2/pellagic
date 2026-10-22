package com.jobagentic.model;

/**
 * One free-text question on an application form and the answer that will be
 * given for it.
 *
 * <p>Empty in this slice: the deterministic packet carries the resume and the
 * cover letter, and the form's own questions are answered by the extension in
 * the customer's browser, where they can be seen. The record exists so that an
 * answer given on the customer's behalf can be attached to the run rather than
 * disappearing into a form.
 */
public record ApplicationAnswer(String question, String answer) {
}
