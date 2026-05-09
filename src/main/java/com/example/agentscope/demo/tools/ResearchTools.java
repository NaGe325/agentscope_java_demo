package com.example.agentscope.demo.tools;

import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.util.List;
import java.util.Map;

/**
 * Mock knowledge base & search tools used by the Researcher agent.
 *
 * <p>In a real production system these would call a vector store, web search API,
 * or internal CRM/wiki. For demo purposes we hardcode a small KB so the pipeline
 * runs deterministically without external services.
 */
public class ResearchTools {

    private static final Map<String, List<String>> KNOWLEDGE_BASE = Map.of(
            "ai-agent",
            List.of(
                    "AI Agent 是基于大语言模型的自主任务执行系统,典型范式为 ReAct(Reasoning + Acting)。",
                    "企业落地 Agent 的三大挑战:可控性、可观测性、与现有系统的集成。",
                    "2025 年主流 Agent 框架:LangGraph、AutoGen、CrewAI,以及 Java 生态的 AgentScope。"),
            "rag",
            List.of(
                    "RAG(Retrieval-Augmented Generation)通过外部知识检索缓解 LLM 的幻觉问题。",
                    "RAG 流程通常包括:文档切片、向量化、相似度检索、Prompt 拼接。",
                    "企业 RAG 常见问题:文档质量、Embedding 模型选型、检索 Top-K 调优。"),
            "mcp",
            List.of(
                    "MCP(Model Context Protocol)是 Anthropic 提出的标准化工具调用协议。",
                    "MCP 让 Agent 可以即插即用地接入数据库、文件系统、浏览器等外部工具。",
                    "AgentScope Java 内置 MCP 客户端,无需自定义集成代码即可对接 MCP server。")
    );

    @Tool(name = "search_knowledge_base", description = "在内部知识库中检索与给定主题相关的资料要点。返回 JSON 格式的事实列表。")
    public String searchKnowledgeBase(
            @ToolParam(name = "topic", description = "主题关键词,例如 'ai-agent' / 'rag' / 'mcp'") String topic) {
        String key = topic == null ? "" : topic.trim().toLowerCase();
        List<String> facts = KNOWLEDGE_BASE.getOrDefault(key, List.of(
                "未找到精确匹配的资料,请换一个关键词,可选: " + String.join(", ", KNOWLEDGE_BASE.keySet())
        ));
        StringBuilder sb = new StringBuilder("{\"topic\":\"").append(key).append("\",\"facts\":[");
        for (int i = 0; i < facts.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(facts.get(i).replace("\"", "\\\"")).append("\"");
        }
        sb.append("]}");
        return sb.toString();
    }

    @Tool(name = "list_topics", description = "列出当前知识库已收录的所有主题关键词。")
    public String listTopics() {
        return String.join(", ", KNOWLEDGE_BASE.keySet());
    }
}