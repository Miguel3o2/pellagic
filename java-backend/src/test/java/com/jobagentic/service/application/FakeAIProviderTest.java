package com.jobagentic.service.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FakeAIProviderTest {

    @Test
    @DisplayName("returns the configured response and records the prompts")
    void returnsResponseAndRecordsPrompt() {
        FakeAIProvider provider = new FakeAIProvider("{\"answer\":\"draft\"}");

        String response = provider.complete("system rules", "user question");

        assertThat(response).isEqualTo("{\"answer\":\"draft\"}");
        assertThat(provider.calls()).hasSize(1);
        assertThat(provider.lastCall().systemPrompt()).isEqualTo("system rules");
        assertThat(provider.lastCall().userPrompt()).isEqualTo("user question");
    }

    @Test
    @DisplayName("a failing provider records the call before throwing")
    void failingProviderRecordsAndThrows() {
        FakeAIProvider provider = FakeAIProvider.failing("provider down");

        assertThatThrownBy(() -> provider.complete("system", "user"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("provider down");
        assertThat(provider.calls()).hasSize(1);
    }

    @Test
    @DisplayName("there is no last call before the first request")
    void noCallBeforeFirstRequest() {
        FakeAIProvider provider = new FakeAIProvider("ok");

        assertThat(provider.lastCall()).isNull();
    }
}
