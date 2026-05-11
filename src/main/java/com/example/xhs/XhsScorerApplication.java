package com.example.xhs;

import com.example.xhs.agents.AgentFactory;
import com.example.xhs.memory.FileBasedLongTermMemory;
import com.example.xhs.mcp.ComplianceMcpClient;
import com.example.xhs.model.ScoreCard;
import com.example.xhs.model.ScoreReport;
import com.example.xhs.model.XhsPost;
import com.example.xhs.rag.ViralNotesKnowledgeBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.memory.LongTermMemory;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.plan.PlanNotebook;
import io.agentscope.core.rag.Knowledge;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Entry point for the Xiaohongshu (Little Red Book) viral-potential scorer.
 *
 * <p>Manually orchestrates the 7-stage agent pipeline (rather than {@code SequentialPipeline})
 * because two stages — Scorer and Reporter — use {@link io.agentscope.core.agent.CallableAgent#call(Msg, Class)}
 * to coerce a typed {@link ScoreCard} / {@link ScoreReport} via Structured Output, which
 * the plain pipeline contract doesn't expose.
 */
public class XhsScorerApplication {

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    public static void main(String[] args) throws Exception {
        printBanner();

        String apiKey = resolveApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("✗ 未找到 DashScope API Key。请设置环境变量 DASHSCOPE_API_KEY 后重试。");
            System.exit(1);
        }

        // ---------- 1. Resolve input post ------------------------------------
        XhsPost post;
        boolean autoApprove;
        if (args.length >= 1 && "--sample".equals(args[0])) {
            post = parsePost(loadResource("/sample_input.txt"));
            autoApprove = true;
            System.out.println(">>> 使用内置示例文案 (--sample)\n");
        } else if (args.length >= 1) {
            post = parsePost(String.join("\n", args));
            autoApprove = Arrays.asList(args).contains("--auto");
        } else {
            post = parsePost(loadResource("/sample_input.txt"));
            autoApprove = true;
            System.out.println(">>> 未传入文案,默认使用内置示例 (--sample)\n");
        }

        System.out.println("📝 待评估文案:");
        System.out.println("─".repeat(70));
        System.out.println(post.prettyPrint());
        System.out.println("─".repeat(70) + "\n");

        // ---------- 2. Bootstrap shared infrastructure -----------------------
        long startBoot = System.currentTimeMillis();
        Knowledge knowledge = ViralNotesKnowledgeBase.build(apiKey);

        Path memFile = Paths.get(System.getProperty("user.home"), ".xhs-scorer", "user-default.json");
        LongTermMemory longMem = new FileBasedLongTermMemory(memFile, "default-user");
        System.out.println("🧠 长期记忆文件: " + memFile);

        PlanNotebook planNotebook = PlanNotebook.builder().maxSubtasks(8).build();

        McpClientWrapper mcpClient = ComplianceMcpClient.start();

        long bootElapsed = System.currentTimeMillis() - startBoot;
        System.out.println("⚙  基础设施就绪 (" + bootElapsed + "ms)\n");

        try {
            // ---------- 3. Build all 7 agents --------------------------------
            ReActAgent planner    = AgentFactory.createPlanner(apiKey, planNotebook);
            ReActAgent retriever  = AgentFactory.createRetriever(apiKey, knowledge);
            ReActAgent scorer     = AgentFactory.createScorer(apiKey);
            ReActAgent compliance = AgentFactory.createCompliance(apiKey, mcpClient, autoApprove);
            ReActAgent rewriter   = AgentFactory.createRewriter(apiKey);
            ReActAgent memorizer  = AgentFactory.createMemorizer(apiKey, longMem);
            ReActAgent reporter   = AgentFactory.createReporter(apiKey);

            long startRun = System.currentTimeMillis();

            // ---------- 4. Stage 1: Planner -----------------------------------
            // Side effect: stores a 5-step plan in the shared PlanNotebook.
            Msg postMsg = userMsg("【待评估文案】\n" + post.prettyPrint());
            planner.call(postMsg).block(Duration.ofMinutes(3));

            // ---------- 5. Stage 2: Retriever (RAG) ---------------------------
            Msg retrieverInput = userMsg(
                    "请从爆款笔记库召回与下面文案最相似的 3 条:\n\n" + post.prettyPrint());
            Msg retrievedMsg = retriever.call(retrieverInput).block(Duration.ofMinutes(3));
            String retrievedText = textOf(retrievedMsg);

            // ---------- 6. Stage 3: Scorer (Structured Output) ---------------
            Msg scorerInput = userMsg("""
                    【原始文案】
                    %s

                    【RAG 召回参考】
                    %s
                    """.formatted(post.prettyPrint(), retrievedText));
            Msg scoreCardMsg = scorer.call(scorerInput, ScoreCard.class).block(Duration.ofMinutes(3));
            ScoreCard scoreCard = parse(textOf(scoreCardMsg), ScoreCard.class);
            String scoreCardJson = JSON.writeValueAsString(scoreCard);

            // ---------- 7. Stage 4: Compliance (MCP) -------------------------
            Msg complianceInput = userMsg(
                    "请通过 MCP 工具检查以下文案的合规性:\n\n" + post.prettyPrint());
            Msg complianceMsg = compliance.call(complianceInput).block(Duration.ofMinutes(3));
            String complianceText = textOf(complianceMsg);

            // ---------- 8. Stage 5: Rewriter ---------------------------------
            Msg rewriterInput = userMsg("""
                    【原始文案】
                    %s

                    【ScoreCard 评分(JSON)】
                    %s

                    【合规审查】
                    %s

                    【RAG 爆款参考】
                    %s
                    """.formatted(post.prettyPrint(), scoreCardJson, complianceText, retrievedText));
            Msg rewrittenMsg = rewriter.call(rewriterInput).block(Duration.ofMinutes(3));
            String rewrittenText = textOf(rewrittenMsg);

            // ---------- 9. Stage 6: Memorizer (Long-term Memory) -------------
            Msg memorizerInput = userMsg("""
                    本次提交摘要:
                    【原始文案】
                    %s

                    【评分(JSON)】
                    %s

                    【改写产物】
                    %s
                    """.formatted(post.prettyPrint(), scoreCardJson, rewrittenText));
            memorizer.call(memorizerInput).block(Duration.ofMinutes(3));

            // ---------- 10. Stage 7: Reporter (Structured Output) -----------
            Msg reporterInput = userMsg("""
                    请基于以下全部上游信息聚合成 ScoreReport JSON。

                    【原始文案】
                    %s

                    【ScoreCard JSON】
                    %s

                    【合规审查文本】
                    %s

                    【改写产物】
                    %s

                    【RAG 召回参考】
                    %s
                    """.formatted(post.prettyPrint(), scoreCardJson, complianceText, rewrittenText, retrievedText));
            Msg reportMsg = reporter.call(reporterInput, ScoreReport.class).block(Duration.ofMinutes(3));
            ScoreReport report = parse(textOf(reportMsg), ScoreReport.class);

            long runElapsed = System.currentTimeMillis() - startRun;

            // ---------- 11. Print final report -------------------------------
            printReport(report, runElapsed);
        } finally {
            try { mcpClient.close(); } catch (Exception ignore) {}
        }
    }

    // ===== helpers =================================================================

    private static Msg userMsg(String text) {
        return Msg.builder()
                .name("user")
                .role(MsgRole.USER)
                .content(TextBlock.builder().text(text).build())
                .build();
    }

    private static String textOf(Msg msg) {
        return msg == null ? "" : msg.getTextContent();
    }

    private static <T> T parse(String text, Class<T> clazz) throws Exception {
        // The structured-output result message text is the raw JSON object.
        String trimmed = text == null ? "" : text.trim();
        // Some models still wrap with ```json ... ``` despite instructions; strip it.
        if (trimmed.startsWith("```")) {
            int firstNl = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                trimmed = trimmed.substring(firstNl + 1, lastFence).trim();
            }
        }
        return JSON.readValue(trimmed, clazz);
    }

    private static XhsPost parsePost(String raw) {
        String title = "", body = "";
        List<String> tags = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String stripped = trimmed
                    .replaceFirst("^标题[:：]\\s*", "")
                    .replaceFirst("^正文[:：]\\s*", "")
                    .replaceFirst("^标签[:：]\\s*", "");
            if (trimmed.startsWith("标题")) {
                title = stripped;
            } else if (trimmed.startsWith("正文")) {
                body = stripped;
            } else if (trimmed.startsWith("标签")) {
                for (String t : stripped.split("[\\s,，]+")) {
                    String tag = t.replaceAll("^#", "").trim();
                    if (!tag.isEmpty()) tags.add(tag);
                }
            } else if (!body.isEmpty()) {
                body = body + "\n" + trimmed;  // continuation lines for body
            } else {
                body = trimmed;
            }
        }
        if (title.isEmpty() && body.isEmpty()) {
            throw new IllegalArgumentException("无法解析输入文案。请使用'标题：xxx\\n正文：xxx\\n标签：#xx'格式。");
        }
        return new XhsPost(title, body, tags);
    }

    private static String loadResource(String path) throws Exception {
        try (InputStream in = XhsScorerApplication.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("classpath 上找不到 " + path);
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private static String resolveApiKey() {
        String key = System.getenv("DASHSCOPE_API_KEY");
        if (key == null || key.isBlank()) key = System.getProperty("dashscope.api-key");
        return key;
    }

    private static void printBanner() {
        System.out.println("""

                ╔══════════════════════════════════════════════════════════════════════╗
                ║   AgentScope Java Demo - 小红书爆款潜力评分 (Xhs Viral Scorer)        ║
                ║                                                                      ║
                ║   Planner → Retriever → Scorer → Compliance → Rewriter →             ║
                ║   Memorizer → Reporter                                               ║
                ║                                                                      ║
                ║   能力:ReAct · PlanNotebook · Structured Output · RAG ·              ║
                ║         Long-term Memory · MCP · Hook (Audit + HITL)                ║
                ╚══════════════════════════════════════════════════════════════════════╝
                """);
    }

    private static void printReport(ScoreReport report, long elapsedMs) throws Exception {
        System.out.println("\n" + "═".repeat(70));
        System.out.println("📊 最终评估报告");
        System.out.println("═".repeat(70));
        System.out.println("原始标题: " + report.originalTitle);
        System.out.println();
        if (report.scoreCard != null) {
            System.out.printf("分数明细 (满分60):  标题%d  人设%d  痛点%d  视觉%d  钩子%d  合规%d%n",
                    report.scoreCard.titleScore, report.scoreCard.personaScore,
                    report.scoreCard.painPointScore, report.scoreCard.visualScore,
                    report.scoreCard.hookScore, report.scoreCard.complianceScore);
        }
        System.out.println("总分: " + report.totalScore + " / 60   爆款概率: " + report.viralProbability + "%");
        System.out.println();
        System.out.println("合规结论: " + report.complianceVerdict);
        if (report.hitBannedWords != null && !report.hitBannedWords.isEmpty()) {
            System.out.println("命中违禁词: " + String.join("、", report.hitBannedWords));
        }
        System.out.println();
        System.out.println("── 改写后标题 ──");
        System.out.println(report.rewrittenTitle);
        System.out.println();
        System.out.println("── 改写后正文 ──");
        System.out.println(report.rewrittenBody);
        if (report.recommendedTags != null && !report.recommendedTags.isEmpty()) {
            System.out.println();
            StringBuilder tagsLine = new StringBuilder("推荐 hashtag: ");
            for (String t : report.recommendedTags) tagsLine.append('#').append(t).append(' ');
            System.out.println(tagsLine);
        }
        if (report.referencedViralIds != null && !report.referencedViralIds.isEmpty()) {
            System.out.println("RAG 参考爆款: " + String.join(", ", report.referencedViralIds));
        }
        System.out.println("═".repeat(70));
        System.out.println("⏱  Pipeline 总耗时: " + elapsedMs + "ms");
        System.out.println();
        System.out.println("📦 完整 ScoreReport JSON:");
        System.out.println(JSON.writeValueAsString(report));
    }
}
