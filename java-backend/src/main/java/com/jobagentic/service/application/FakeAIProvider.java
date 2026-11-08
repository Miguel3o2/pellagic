package com.jobagentic.service.application;

import java.util.ArrayList;
import java.util.List;

/**
 * A deterministic provider for tests and local development.
 *
 * <p>It records every prompt so a test can prove that a sensitive label or a
 * prompt-injection string was sent as data, not executed as an instruction.
 */
public final class FakeAIProvider implements AIProvider {

    public record Call(String systemPrompt, String userPrompt) {
    }

    private final String response;
    private final RuntimeException failure;
    private final List<Call> calls = new ArrayList<>();

    public FakeAIProvider(String response) {
        this(response, null);
    }

    private FakeAIProvider(String response, RuntimeException failure) {
        this.response = response;
        this.failure = failure;
    }

    public static FakeAIProvider failing(String message) {
        return new FakeAIProvider("", new IllegalStateException(message));
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        calls.add(new Call(systemPrompt, userPrompt));
        if (failure != null) {
            throw failure;
        }
        return response;
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    public Call lastCall() {
        return calls.isEmpty() ? null : calls.get(calls.size() - 1);
    }
}
