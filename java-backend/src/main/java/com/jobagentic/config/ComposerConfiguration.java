package com.jobagentic.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobagentic.service.application.AIProvider;
import com.jobagentic.service.application.ComposerProperties;
import com.jobagentic.service.application.OpenAiCompatibleProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Supplies a model provider only when one is explicitly configured.
 *
 * <p>The default is no provider. A deployment that forgets to set
 * {@code APP_COMPOSER_PROVIDER} gets the deterministic packet, not a surprise
 * bill or a call to an endpoint nobody chose.
 */
@Configuration
public class ComposerConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "app.composer", name = "provider", havingValue = "openai")
    public AIProvider openAiCompatibleProvider(
        ComposerProperties properties,
        ObjectMapper objectMapper
    ) {
        return new OpenAiCompatibleProvider(properties, objectMapper);
    }
}
