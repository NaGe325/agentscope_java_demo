package com.example.agentscope.demo.agents;

import com.example.agentscope.demo.hooks.PipelineLoggingHook;
import com.example.agentscope.demo.tools.ResearchTools;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.formatter.dashscope.DashScopeChatFormatter;
import io.agentscope.core.memory.InMemoryMemory;
import io.agentscope.core.model.DashScopeChatModel;
import io.agentscope.core.tool.Toolkit;

/**
 * Factory for the four specialized agents in the editorial pipeline.
 *
 * <p>Each agent shares the same DashScope (qwen-plus) backbone but is shaped
 * by a distinct system prompt and -- in the Researcher's case -- a custom toolkit.
 * This is the "specialization through prompts + tools" pattern that makes
 * multi-agent systems easy to compose.
 */
public final class AgentFactory {

    private AgentFactory() {}

    public static ReActAgent createResearcher(String apiKey) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new ResearchTools());

        return ReActAgent.builder()
                .name("Researcher")
                .description("研究员:负责检索资料,产出要点清单")
                .sysPrompt("""
                        你是一名专业的研究员。给定主题后,你需要:
                        1. 调用 search_knowledge_base 工具检索相关资料(可以多次调用不同关键词)。
                        2. 整理 3-5 条核心要点,以 Markdown 列表输出。
                        3. 如果知识库无相关内容,如实说明。
                        只输出要点,不要正文。""")
                .model(buildModel(apiKey))
                .toolkit(toolkit)
                .memory(new InMemoryMemory())
                .maxIters(8)
                .hook(new PipelineLoggingHook("Researcher"))
                .build();
    }

    public static ReActAgent createWriter(String apiKey) {
        return ReActAgent.builder()
                .name("Writer")
                .description("撰稿人:基于研究要点撰写文章草稿")
                .sysPrompt("""
                        你是一名科技专栏作家。基于上一步研究员产出的要点,
                        撰写一篇 300-500 字的中文文章草稿,要求:
                        - 有清晰的开头、主体、结尾
                        - 语言流畅,避免堆砌专业术语
                        - 不要照搬要点,要重新组织成段落
                        只输出文章正文,不要前言后记。""")
                .model(buildModel(apiKey))
                .toolkit(new Toolkit())
                .memory(new InMemoryMemory())
                .hook(new PipelineLoggingHook("Writer"))
                .build();
    }

    public static ReActAgent createReviewer(String apiKey) {
        return ReActAgent.builder()
                .name("Reviewer")
                .description("审稿人:对草稿进行质量审查")
                .sysPrompt("""
                        你是一名严格的审稿人。请审阅前一位作者的文章草稿,从以下维度打分(1-10)并给出修改建议:
                        - 准确性 (Accuracy)
                        - 可读性 (Readability)
                        - 结构性 (Structure)
                        请按以下格式输出:

                        ## 评分
                        - 准确性: X/10
                        - 可读性: X/10
                        - 结构性: X/10

                        ## 修改建议
                        1. ...
                        2. ...

                        ## 原文
                        (原样保留作者的草稿,以便下游 Agent 使用)
                        """)
                .model(buildModel(apiKey))
                .toolkit(new Toolkit())
                .memory(new InMemoryMemory())
                .hook(new PipelineLoggingHook("Reviewer"))
                .build();
    }

    public static ReActAgent createEditor(String apiKey) {
        return ReActAgent.builder()
                .name("Editor")
                .description("主编:整合审稿建议,产出终稿")
                .sysPrompt("""
                        你是主编。基于上游传入的内容(包含原稿和审稿建议),产出终稿。
                        要求:
                        - 吸收审稿人的所有合理建议
                        - 保持文章 300-500 字的篇幅
                        - 在文末附上一行【主编批注】,简述本次修订要点
                        只输出终稿,不要前言。""")
                .model(buildModel(apiKey))
                .toolkit(new Toolkit())
                .memory(new InMemoryMemory())
                .hook(new PipelineLoggingHook("Editor"))
                .build();
    }

    private static DashScopeChatModel buildModel(String apiKey) {
        return DashScopeChatModel.builder()
                .apiKey(apiKey)
                .modelName("qwen-plus")
                .stream(true)
                .enableThinking(false)
                .formatter(new DashScopeChatFormatter())
                .build();
    }
}
