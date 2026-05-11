package com.example.xhs.core;

import io.agentscope.core.formatter.dashscope.DashScopeChatFormatter;
import io.agentscope.core.model.DashScopeChatModel;

/**
 * Centralised DashScope chat-model builder.
 *
 * <p>Lives in the {@code core} sub-package to mirror the AgentScope monorepo split:
 * {@code agentscope-core} contains framework-level infrastructure that every extension
 * depends on, but never the reverse.
 */
public final class ModelFactory {

    private ModelFactory() {}

    /** Default qwen-plus backbone used by every agent in the pipeline. */
    public static DashScopeChatModel qwenPlus(String apiKey) {
        return DashScopeChatModel.builder()
                .apiKey(apiKey)
                .modelName("qwen-plus")
                .stream(true)
                .enableThinking(false)
                .formatter(new DashScopeChatFormatter())
                .build();
    }
}
