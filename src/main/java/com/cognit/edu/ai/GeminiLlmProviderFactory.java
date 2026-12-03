package com.cognit.edu.ai;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.googleai.GoogleAiEmbeddingModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class GeminiLlmProviderFactory implements LlmProviderFactory {

    public static final String PROVIDER = "gemini";

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public ChatModel createChatModel(LlmSettings settings) {
        return GoogleAiGeminiChatModel.builder()
                .apiKey(settings.apiKey())
                .modelName(settings.model())
                .temperature(0.2)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    @Override
    public EmbeddingModel createEmbeddingModel(LlmSettings settings) {
        return GoogleAiEmbeddingModel.builder()
                .apiKey(settings.apiKey())
                .modelName(settings.embeddingModel())
                .outputDimensionality(settings.embeddingDimensions())
                .timeout(Duration.ofSeconds(30))
                .build();
    }
}
