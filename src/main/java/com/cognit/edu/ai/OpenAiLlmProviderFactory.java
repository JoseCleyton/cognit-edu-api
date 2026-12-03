package com.cognit.edu.ai;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class OpenAiLlmProviderFactory implements LlmProviderFactory {

    public static final String PROVIDER = "openai";

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public ChatModel createChatModel(LlmSettings settings) {
        return OpenAiChatModel.builder()
                .apiKey(settings.apiKey())
                .modelName(settings.model())
                .temperature(1.0)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    @Override
    public EmbeddingModel createEmbeddingModel(LlmSettings settings) {
        return OpenAiEmbeddingModel.builder()
                .apiKey(settings.apiKey())
                .modelName(settings.embeddingModel())
                .dimensions(settings.embeddingDimensions())
                .timeout(Duration.ofSeconds(30))
                .build();
    }
}
