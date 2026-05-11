package com.example.xhs.extensions.scoring;

import com.example.xhs.core.ModelFactory;
import com.example.xhs.extensions.hooks.AuditHook;
import com.example.xhs.extensions.hooks.HumanInTheLoopHook;
import com.example.xhs.extensions.profile.CreatorProfile;
import com.example.xhs.extensions.profile.CreatorProfileTool;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.memory.InMemoryMemory;
import io.agentscope.core.memory.LongTermMemory;
import io.agentscope.core.memory.LongTermMemoryMode;
import io.agentscope.core.plan.PlanNotebook;
import io.agentscope.core.rag.Knowledge;
import io.agentscope.core.rag.KnowledgeRetrievalTools;
import io.agentscope.core.rag.RAGMode;
import io.agentscope.core.rag.model.RetrieveConfig;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import java.time.Duration;

/**
 * Factory for the six specialised <em>scoring-pipeline</em> agents (Planner /
 * Retriever / Scorer / Compliance / Rewriter / Memorizer / Reporter).
 *
 * <p>Each agent now receives the loaded {@link CreatorProfile} either:
 * <ul>
 *   <li>As a prompt-suffix block — when the agent always needs the full positioning
 *       (Scorer, Rewriter, Reporter).</li>
 *   <li>As a {@link CreatorProfileTool} registered in its toolkit — when the agent
 *       only needs slices on demand (Retriever, Memorizer).</li>
 * </ul>
 *
 * <p>This is what makes the scoring "for this specific creator" rather than abstract.
 */
public final class ScoringAgents {

    private ScoringAgents() {}

    // ---------- 1. Planner ----------------------------------------------------
    public static ReActAgent createPlanner(String apiKey, PlanNotebook planNotebook) {
        return ReActAgent.builder()
                .name("Planner")
                .description("规划师:把'判断小红书文案'拆解成有序子任务,写入 PlanNotebook")
                .sysPrompt("""
                        你是流水线规划师。收到一篇待评估的小红书文案后,你必须使用 PlanNotebook 工具
                        创建一个包含以下 5 个子任务的执行计划(顺序固定):
                          1. 检索相似爆款笔记
                          2. 七维度打分(含人设契合度)
                          3. 合规与违禁词扫描
                          4. 优化改写
                          5. 沉淀用户偏好
                        计划创建完成后,直接以一句话确认: "已创建 5 步执行计划"。
                        不要自己执行任务,只创建计划。""")
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(new Toolkit())
                .planNotebook(planNotebook)
                .enablePlan()
                .memory(new InMemoryMemory())
                .maxIters(4)
                .hook(new AuditHook("Planner"))
                .build();
    }

    // ---------- 2. Retriever (RAG) -------------------------------------------
    public static ReActAgent createRetriever(String apiKey, Knowledge knowledge, CreatorProfile profile) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new KnowledgeRetrievalTools(knowledge,
                RetrieveConfig.builder().limit(3).scoreThreshold(0.0).build()));
        toolkit.registerTool(new CreatorProfileTool(profile));

        return ReActAgent.builder()
                .name("Retriever")
                .description("检索员:从外部爆款笔记知识库召回最相似的 3 条,作为改写参考")
                .sysPrompt("""
                        你是 RAG 检索员。
                        - 可选:调用 get_creator_positioning 了解博主的内容支柱,以便选择更贴合的检索词。
                        - 然后调用 retrieveKnowledge 工具从"小红书爆款笔记库"召回 3 条最相似的笔记。
                        召回后,以以下格式输出:

                        ## 召回参考
                        - [v0X|品类] 标题 — 套路: ... — 赞数
                        - [v0Y|品类] 标题 — 套路: ... — 赞数
                        - [v0Z|品类] 标题 — 套路: ... — 赞数

                        不要做评分或改写。""")
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .knowledge(knowledge)
                .ragMode(RAGMode.AGENTIC)
                .retrieveConfig(RetrieveConfig.builder().limit(3).build())
                .memory(new InMemoryMemory())
                .maxIters(4)
                .hook(new AuditHook("Retriever"))
                .build();
    }

    // ---------- 3. Scorer (Structured Output) --------------------------------
    public static ReActAgent createScorer(String apiKey, CreatorProfile profile) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new CreatorProfileTool(profile));

        return ReActAgent.builder()
                .name("Scorer")
                .description("评分员:7 维度打分(含人设契合度),严格按 ScoreCard schema 输出 JSON")
                .sysPrompt("""
                        你是小红书爆款评分专家。基于上游传入的【原始文案】和【召回参考】,
                        从以下 7 个维度对原始文案严格打分(每项 0-10):
                          - titleScore       标题吸引力:数字、悬念、对比、痛点
                          - personaScore     人设真实感:第一人称、生活细节
                          - painPointScore   痛点共鸣:是否击中目标人群的真实痛点
                          - visualScore      视觉/排版:emoji、分段、画面感
                          - hookScore        互动钩子:结尾引导评论/收藏
                          - complianceScore  合规性:绝对化用语/夸大宣传扣分
                          - personaFitScore  博主调性契合度:与博主定位、受众、爆款套路的吻合程度

                        给 personaFitScore 之前,必须调用 get_creator_positioning、
                        get_audience_profile、get_creator_winning_patterns 至少各一次,
                        以确认评分基准。

                        同时给出 3-5 条具体的 suggestions 和 2-3 句的 overallComment。
                        必须以 ScoreCard JSON 格式输出,不要写 markdown 包裹,不要写其他说明。

                        参考:
                        %s
                        """.formatted(profile.toPromptBlock()))
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .memory(new InMemoryMemory())
                .maxIters(6)
                .hook(new AuditHook("Scorer"))
                .build();
    }

    // ---------- 4. Compliance (MCP) ------------------------------------------
    public static ReActAgent createCompliance(String apiKey, McpClientWrapper mcpClient, boolean autoApproveHITL) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerMcpClient(mcpClient).block(Duration.ofSeconds(15));

        return ReActAgent.builder()
                .name("Compliance")
                .description("合规审查员:通过 MCP 调用违禁词检查工具")
                .sysPrompt("""
                        你是合规审查员。必须调用 check_banned_words 工具(由 MCP server 提供),
                        把【原始文案】的标题+正文+标签拼成一段完整文本作为 text 参数传入。
                        拿到工具返回的 JSON 后,提炼为以下格式:

                        ## 合规审查
                        - 风险等级: <high/medium/low/none>
                        - 命中违禁词: <逗号分隔,无则写"无">
                        - 处置建议: <verdict 字段>

                        若风险等级为 high,务必明确指出"不建议直接发布"。""")
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .memory(new InMemoryMemory())
                .maxIters(4)
                .hook(new AuditHook("Compliance"))
                .hook(new HumanInTheLoopHook(autoApproveHITL))
                .build();
    }

    // ---------- 5. Rewriter --------------------------------------------------
    public static ReActAgent createRewriter(String apiKey, CreatorProfile profile) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new CreatorProfileTool(profile));

        return ReActAgent.builder()
                .name("Rewriter")
                .description("改写师:基于评分、合规、参考爆款 + 博主画像,产出契合调性的优化文案")
                .sysPrompt("""
                        你是小红书爆款改写师。基于上游提供的:
                          - 原始文案
                          - 7 维度评分(ScoreCard,含 personaFitScore)
                          - 合规审查结果(必须移除所有命中的违禁词)
                          - RAG 召回的 3 条相似爆款(参考其套路)
                          - 博主画像与爆款套路(见下方+工具)

                        产出一份优化版本,严格按以下 markdown 输出:

                        ## 改写后标题
                        (一行,带 1-2 个 emoji,80 字内,必须命中博主"必须包含"清单中至少 2 项)

                        ## 改写后正文
                        (3-4 段,带场景细节和痛点共鸣,300-500 字,贴合博主调性与核心受众)

                        ## 推荐 hashtag
                        - #xx
                        - #xx
                        - ...(3-6 个,优先采用博主常用 tag 模板)

                        要求:
                        - 不引入任何违禁词
                        - 吸收 ScoreCard 的 suggestions
                        - 借鉴爆款套路但不要照抄
                        - 调用 get_creator_winning_patterns 确认必须包含/避免的元素

                        参考:
                        %s
                        """.formatted(profile.toPromptBlock()))
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .memory(new InMemoryMemory())
                .maxIters(6)
                .hook(new AuditHook("Rewriter"))
                .build();
    }

    // ---------- 6. Memorizer (Long-term Memory) ------------------------------
    public static ReActAgent createMemorizer(String apiKey, LongTermMemory longTermMemory) {
        return ReActAgent.builder()
                .name("Memorizer")
                .description("记忆员:把本次提交的画像沉淀到 Long-term Memory")
                .sysPrompt("""
                        你是用户画像记忆员。基于本次提交(原始文案 + ScoreCard + 改写版本),
                        提炼并通过 retrieve_from_memory / record_to_memory 等长期记忆工具
                        记录以下三类标签到该用户的长期画像中:
                          - preferred_categories: 这次涉及的品类(如 大厂面经/求职tips/CS自学)
                          - common_style_traits: 这次文案体现的写作风格(如 第一人称/数字开头/emoji密集)
                          - recurring_pitfalls: 这次的主要短板(如 含违禁词/缺互动钩子/与博主调性偏离)
                        最终输出一句话: "已沉淀 N 条画像标签到用户长期记忆"。""")
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(new Toolkit())
                .longTermMemory(longTermMemory)
                .longTermMemoryMode(LongTermMemoryMode.BOTH)
                .longTermMemoryAsyncRecord(false)
                .memory(new InMemoryMemory())
                .maxIters(6)
                .hook(new AuditHook("Memorizer"))
                .build();
    }

    // ---------- 7. Reporter (Structured Output) ------------------------------
    public static ReActAgent createReporter(String apiKey, CreatorProfile profile) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new CreatorProfileTool(profile));

        return ReActAgent.builder()
                .name("Reporter")
                .description("汇报员:把所有上游产物聚合成最终 ScoreReport JSON")
                .sysPrompt("""
                        你是最终汇报员。把上游提供的所有信息聚合成一份完整 ScoreReport JSON,
                        字段包括:
                          - originalTitle      原始文案标题
                          - scoreCard          上游产出的 7 维度评分(直接复用,含 personaFitScore)
                          - totalScore         7 项分数之和(满分 70)
                          - viralProbability   totalScore*100/70 取整
                          - complianceVerdict  合规审查的 verdict 摘要
                          - hitBannedWords     命中违禁词列表
                          - rewrittenTitle / rewrittenBody / recommendedTags  改写产物
                          - referencedViralIds RAG 召回的笔记 id 列表

                        推荐 tag 时,可选地调用 get_publishing_strategy 拿到博主常用 tag 模板作为兜底。
                        必须以 ScoreReport JSON 格式输出,不要写 markdown 包裹,不要写其他说明。""")
                .model(ModelFactory.qwenPlus(apiKey))
                .toolkit(toolkit)
                .memory(new InMemoryMemory())
                .maxIters(6)
                .hook(new AuditHook("Reporter"))
                .build();
    }
}
