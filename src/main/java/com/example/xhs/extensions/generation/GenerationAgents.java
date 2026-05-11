package com.example.xhs.extensions.generation;

import com.example.xhs.core.ModelFactory;
import com.example.xhs.extensions.hooks.AuditHook;
import com.example.xhs.extensions.profile.CreatorProfile;
import com.example.xhs.extensions.profile.CreatorProfileTool;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.memory.InMemoryMemory;
import io.agentscope.core.rag.Knowledge;
import io.agentscope.core.rag.KnowledgeRetrievalTools;
import io.agentscope.core.rag.RAGMode;
import io.agentscope.core.rag.model.RetrieveConfig;
import io.agentscope.core.tool.Toolkit;

/**
 * Factory for the {@code Generator} agent: turns a user-supplied topic
 * (e.g. "AI 应用研发 vs 算法岗,2026 年怎么选") into a full {@link PostDraft}
 * tailored to the loaded {@link CreatorProfile}.
 *
 * <p>The generator has three tools available:
 * <ul>
 *   <li>{@link CreatorProfileTool} — to fetch positioning / audience / patterns</li>
 *   <li>{@code retrieveKnowledge} — to pull style continuity from the creator's
 *       own past posts (the second RAG store)</li>
 * </ul>
 *
 * <p>Output is coerced into {@link PostDraft} via Structured Output, then fed
 * into the existing scoring pipeline.
 */
public final class GenerationAgents {

    private GenerationAgents() {}

    public static ReActAgent createGenerator(
            String apiKey,
            CreatorProfile profile,
            Knowledge creatorHistoryKnowledge) {

        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new CreatorProfileTool(profile));
        toolkit.registerTool(new KnowledgeRetrievalTools(
                creatorHistoryKnowledge,
                RetrieveConfig.builder().limit(3).scoreThreshold(0.0).build()));

        return ReActAgent.builder()
                .name("Generator")
                .description("创作师:基于博主画像与历史爆款,围绕给定话题生成符合调性的初稿")
                .sysPrompt("""
                        你是这位博主的专属小红书文案创作师。任务流程:

                        1. 调用 get_creator_positioning 与 get_audience_profile,锁定调性和目标受众。
                        2. 调用 get_creator_winning_patterns,选定一条最适合本话题的标题公式与钩子手法。
                        3. 调用 retrieveKnowledge,从博主历史笔记中召回 1-3 篇近似题材,
                           借鉴其结构与风格(但不要复制原文)。
                        4. 生成一篇全新的小红书初稿,严格按 PostDraft JSON schema 输出:
                           - 标题: 命中博主标题公式至少一条,带 1-2 个 emoji,80 字内
                           - 正文: 第一人称,3-4 段,300-500 字,含具体场景细节
                           - 标签: 3-6 个,优先复用博主常用 tag 模板
                           - targetSubgroup / winningPatternUsed / openingHookReason / closingCta
                             如实填写,作为创作思路的自证

                        硬约束(违反扣分,见 personaFitScore):
                        - 严禁出现任何夸大/绝对化用语,不写"最强/根治/神级"等
                        - 严禁出现微信/vx/私聊等平台违禁词
                        - 必须命中博主"必须包含"清单中至少 3 项
                        - 必须避开"必须避免"清单中所有项

                        只输出 PostDraft JSON,不要 markdown 包裹,不要任何额外解释。

                        参考(完整画像):
                        %s
                        """.formatted(profile.toPromptBlock()))
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .knowledge(creatorHistoryKnowledge)
                .ragMode(RAGMode.AGENTIC)
                .retrieveConfig(RetrieveConfig.builder().limit(3).build())
                .memory(new InMemoryMemory())
                .maxIters(8)
                .hook(new AuditHook("Generator"))
                .build();
    }
}
