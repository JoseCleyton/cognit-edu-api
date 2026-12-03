package com.cognit.edu.ai;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;

/** Creates the LLM models of one provider; selected by the cognit.ai.provider property. */
public interface LlmProviderFactory {

    /** Value of cognit.ai.provider handled by this factory. */
    String provider();

    ChatModel createChatModel(LlmSettings settings);

    EmbeddingModel createEmbeddingModel(LlmSettings settings);
}
