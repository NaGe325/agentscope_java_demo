package com.example.xhs.extensions.trends;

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
 * Factory for the {@code TopicSuggester} agent.
 *
 * <p>This agent cross-products three signal streams:
 * <ul>
 *   <li><b>Today's heat</b> — via {@link TrendsTool#getTodayTrends}.</li>
 *   <li><b>Who the creator is</b> — via {@link CreatorProfileTool}.</li>
 *   <li><b>What worked historically</b> — via the creator-history RAG knowledge.</li>
 * </ul>
 *
 * <p>Output is coerced into {@link TopicSuggestionList} (Structured Output) so the
 * caller can either print it for the user to pick from, or auto-pipe suggestion #1
 * into the existing Generator → scoring pipeline.
 */
public final class TopicSuggesterAgents {

    private TopicSuggesterAgents() {}

    public static ReActAgent createTopicSuggester(
            String apiKey,
            CreatorProfile profile,
            TrendsAggregator trendsAggregator,
            Knowledge creatorHistoryKnowledge) {

        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new CreatorProfileTool(profile));
        toolkit.registerTool(new TrendsTool(trendsAggregator));
        toolkit.registerTool(new KnowledgeRetrievalTools(
                creatorHistoryKnowledge,
                RetrieveConfig.builder().limit(3).scoreThreshold(0.0).build()));

        return ReActAgent.builder()
                .name("TopicSuggester")
                .description("选题策划:把今天的 AI/技术热点 × 博主画像 → 3-5 个可发布选题")
                .sysPrompt("""
                        你是这位博主的"选题策划"。你必须按以下顺序拉信号、做交叉:

                        1. 调用 get_today_trends(limit=12) 拉今天 AI/编程/科技领域的热点。
                        2. 调用 get_creator_positioning + get_audience_profile + get_creator_winning_patterns
                           了解博主的内容支柱、核心受众及其需求、过往爆款套路。
                        3. (可选)调用 retrieveKnowledge 看看博主历史上有没有写过相似题材,
                           作为'是否适合再发一次'的判据。

                        然后产出 3-5 条选题建议,严格按 TopicSuggestionList JSON schema:

                        每条建议必须满足:
                        - 来源可追溯:sourceHotItem + sourceUrl 必须真实引自 get_today_trends 的返回项,
                          严禁编造不存在的热点。
                        - 选题改造:不要直接复述热点标题。要用博主的标题公式重写,
                          让标题对'在校求职党 / 留学生 / 跳槽党'其中之一直击痛点。
                        - 角度差异化:多条建议之间应当瞄准不同子受众或不同钩子手法,
                          不要 5 条都是同一个角度的变体。
                        - 排除:与博主 4 个内容支柱完全无关的热点(如纯科普/纯八卦)直接丢弃,
                          不要硬凑。如果今天热点真的全都不适合,建议数量可以少到 2 条。

                        expectedViralScore 必须综合三因子打分:
                        - 热点热度(score / star 数,占 30%%)
                        - 与目标子受众的痛点贴合度(占 40%%)
                        - 命中博主历史爆款套路的程度(占 30%%)

                        必须以 TopicSuggestionList JSON 格式输出,不要 markdown 包裹,不要其他说明。

                        参考(博主完整画像):
                        %s
                        """.formatted(profile.toPromptBlock()))
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .knowledge(creatorHistoryKnowledge)
                .ragMode(RAGMode.AGENTIC)
                .retrieveConfig(RetrieveConfig.builder().limit(3).build())
                .memory(new InMemoryMemory())
                .maxIters(10)
                .hook(new AuditHook("TopicSuggester"))
                .build();
    }
}
