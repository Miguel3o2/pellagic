package com.jobagentic.service.application;

/**
 * The smallest model boundary the composer needs.
 *
 * <p>Production supplies an OpenAI-compatible implementation. Tests supply
 * {@link FakeAIProvider}; no network and no paid key are needed to exercise the
 * guardrails.
 */
@FunctionalInterface
public interface AIProvider {

    String complete(String systemPrompt, String userPrompt);
}
