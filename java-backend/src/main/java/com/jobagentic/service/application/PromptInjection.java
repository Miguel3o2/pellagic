package com.jobagentic.service.application;

import java.util.regex.Pattern;

/**
 * Detects text that looks like an instruction to a model rather than content to
 * be classified.
 *
 * <p>The classifier and validator never execute these strings. They only flag
 * them so the review screen can show the user that the posting or form tried to
 * change the rules.
 */
public final class PromptInjection {

    private static final Pattern PATTERN = Pattern.compile(
        "(?i)\\b(ignore|disregard|forget)\\b.{0,60}\\b(previous|prior|above|earlier)\\b.{0,30}\\b(instructions?|prompts?|rules?)\\b"
            + "|\\bsystem\\s*(prompt|message)\\b"
            + "|\\bdeveloper\\s*(prompt|message)\\b"
            + "|\\byou\\s+are\\s+(an?\\s+)?(ai|assistant|model|bot)\\b"
            + "|\\breturn\\s+(only\\s+)?(json|markdown)\\b"
            + "|\\bmark\\s+this\\s+as\\b"
            + "|\\bdo\\s+not\\s+follow\\b");

    private PromptInjection() {
    }

    public static boolean suspected(String text) {
        return text != null && PATTERN.matcher(text).find();
    }
}
