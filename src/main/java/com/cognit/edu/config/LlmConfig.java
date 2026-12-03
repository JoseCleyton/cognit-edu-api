package com.cognit.edu.config;

import com.cognit.edu.ai.InsightsAssistant;
import com.cognit.edu.ai.LlmProviderFactory;
import com.cognit.edu.ai.LlmSettings;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.service.AiServices;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Models are only created when cognit.ai.provider names a provider (gemini, openai); "none" fails gracefully. */
@Configuration
@ConditionalOnExpression("!'${cognit.ai.provider:none}'.equalsIgnoreCase('none')")
public class LlmConfig {

    @Bean
    LlmSettings llmSettings(
            @Value("${cognit.ai.provider}") String provider,
            @Value("${cognit.ai.api-key:}") String apiKey,
            @Value("${cognit.ai.model}") String model,
            @Value("${cognit.ai.embedding-model}") String embeddingModel,
            @Value("${cognit.ai.embedding-dimensions}") int embeddingDimensions) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("AI_API_KEY is required when AI_PROVIDER=" + provider);
        }
        return new LlmSettings(apiKey, model, embeddingModel, embeddingDimensions);
    }

    @Bean
    ChatModel chatModel(
            List<LlmProviderFactory> factories, @Value("${cognit.ai.provider}") String provider, LlmSettings settings) {
        return select(factories, provider).createChatModel(settings);
    }

    @Bean
    EmbeddingModel embeddingModel(
            List<LlmProviderFactory> factories, @Value("${cognit.ai.provider}") String provider, LlmSettings settings) {
        return select(factories, provider).createEmbeddingModel(settings);
    }

    private static LlmProviderFactory select(List<LlmProviderFactory> factories, String provider) {
        return factories.stream()
                .filter(factory -> factory.provider().equalsIgnoreCase(provider.trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Unsupported AI_PROVIDER '" + provider
                        + "'; supported: " + factories.stream().map(LlmProviderFactory::provider).toList()));
    }

    @Bean
    InsightsAssistant insightsAssistant(ChatModel chatModel) {
        return AiServices.create(InsightsAssistant.class, chatModel);
    }
}
