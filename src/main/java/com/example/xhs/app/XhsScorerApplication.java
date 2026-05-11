package com.example.xhs.app;

import com.example.xhs.core.XhsPost;
import com.example.xhs.extensions.generation.GenerationAgents;
import com.example.xhs.extensions.generation.PostDraft;
import com.example.xhs.extensions.mcp.ComplianceMcpClient;
import com.example.xhs.extensions.memory.FileBasedLongTermMemory;
import com.example.xhs.extensions.profile.CreatorProfile;
import com.example.xhs.extensions.profile.CreatorProfileLoader;
import com.example.xhs.extensions.rag.CreatorPostsKnowledgeBase;
import com.example.xhs.extensions.rag.ViralNotesKnowledgeBase;
import com.example.xhs.extensions.scoring.ScoreCard;
import com.example.xhs.extensions.scoring.ScoreReport;
import com.example.xhs.extensions.scoring.ScoringAgents;
import com.example.xhs.extensions.trends.TopicSuggesterAgents;
import com.example.xhs.extensions.trends.TopicSuggestion;
import com.example.xhs.extensions.trends.TopicSuggestionList;
import com.example.xhs.extensions.trends.TrendItem;
import com.example.xhs.extensions.trends.TrendsAggregator;
import com.example.xhs.extensions.trends.source.DevToSource;
import com.example.xhs.extensions.trends.source.GithubTrendingSource;
import com.example.xhs.extensions.trends.source.HackerNewsSource;
import com.example.xhs.extensions.trends.source.SixtySecondsHotListSource;
import com.example.xhs.extensions.trends.source.TrendSource;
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
import java.util.List;

/**
 * Entry point. Five modes:
 *
 * <table>
 *   <tr><th>Flag</th><th>What it does</th></tr>
 *   <tr><td>{@code --score}</td>
 *       <td>Grade a user-supplied (or sample) post — 7-stage pipeline,
 *           with personaFitScore + creator-aware Scorer/Rewriter.</td></tr>
 *   <tr><td>{@code --generate "话题"}</td>
 *       <td>Ask Generator to draft a brand-new post for the loaded creator,
 *           then pipe it through the same scoring pipeline.</td></tr>
 *   <tr><td>{@code --trends}</td>
 *       <td>Just pull today's AI/coding hotspots (HN + GH Trending) and print.
 *           No LLM, fast (~5s).</td></tr>
 *   <tr><td>{@code --suggest}</td>
 *       <td>Cross today's hotspots × CreatorProfile → 3-5 ranked topic ideas.
 *           No scoring/generation, ~30s.</td></tr>
 *   <tr><td>{@code --suggest-and-write}</td>
 *       <td>--suggest, then auto-feed the top suggestion into Generator,
 *           then full scoring pipeline. ~3 min, end-to-end.</td></tr>
 * </table>
 */
public class XhsScorerApplication {

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private enum Mode { SCORE, GENERATE, TRENDS, SUGGEST, SUGGEST_AND_WRITE }

    public static void main(String[] args) throws Exception {
        printBanner();

        // ---------- 1. CLI parsing ------------------------------------------
        Mode mode = Mode.SCORE;
        String topic = null;
        boolean autoApprove = false;
        XhsPost initialPost = null;
        List<String> freeArgs = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--sample" -> {
                    mode = Mode.SCORE;
                    initialPost = parsePost(loadResource("/sample_input.txt"));
                    autoApprove = true;
                }
                case "--score" -> mode = Mode.SCORE;
                case "--generate" -> {
                    mode = Mode.GENERATE;
                    if (i + 1 < args.length) topic = args[++i];
                }
                case "--trends" -> mode = Mode.TRENDS;
                case "--suggest" -> mode = Mode.SUGGEST;
                case "--suggest-and-write" -> {
                    mode = Mode.SUGGEST_AND_WRITE;
                    autoApprove = true;   // unattended by nature
                }
                case "--auto" -> autoApprove = true;
                default -> freeArgs.add(a);
            }
        }

        // ---------- 2. Trends-only mode short-circuits before API-key check
        if (mode == Mode.TRENDS) {
            runTrendsOnly();
            return;
        }

        String apiKey = resolveApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("✗ 未找到 DashScope API Key。请设置环境变量 DASHSCOPE_API_KEY 后重试。");
            System.exit(1);
        }

        CreatorProfile profile = CreatorProfileLoader.load();
        printProfileHeader(profile);

        // ---------- 3. Mode-specific input resolution ----------------------
        switch (mode) {
            case SCORE -> {
                if (initialPost == null) {
                    if (!freeArgs.isEmpty()) {
                        initialPost = parsePost(String.join("\n", freeArgs));
                    } else {
                        initialPost = parsePost(loadResource("/sample_input.txt"));
                        autoApprove = true;
                        System.out.println(">>> 未传入文案,默认使用内置示例 (--sample)\n");
                    }
                }
                runScore(apiKey, profile, initialPost, autoApprove);
            }
            case GENERATE -> {
                if (topic == null || topic.isBlank()) {
                    System.err.println("✗ --generate 需要紧跟一个话题字符串");
                    System.exit(1);
                }
                runGenerate(apiKey, profile, topic, autoApprove);
            }
            case SUGGEST -> runSuggest(apiKey, profile, autoApprove);
            // Backward-compat: --suggest-and-write is now an alias of `--suggest --auto`,
            // i.e. unattended mode that always picks #1.
            case SUGGEST_AND_WRITE -> runSuggest(apiKey, profile, true);
            default -> throw new IllegalStateException("unreachable");
        }
    }

    // ===== mode: --trends ==========================================================

    private static void runTrendsOnly() {
        long t0 = System.currentTimeMillis();
        System.out.println("🔥 拉取今天 AI/编程/科技热点...\n");
        TrendsAggregator agg = buildTrendsAggregator();
        List<TrendItem> items = agg.fetchAll();
        printTrends(items);
        System.out.println("⏱  耗时: " + (System.currentTimeMillis() - t0) + "ms");
    }

    private static TrendsAggregator buildTrendsAggregator() {
        // 5 sources: 2 English (HN + GH Trending) + 2 Chinese (Weibo + Zhihu via vvhan) +
        // 1 English-dev (DEV.to). All free, no API key.
        List<TrendSource> sources = List.of(
                new HackerNewsSource(),
                new GithubTrendingSource("python"),
                new SixtySecondsHotListSource("weibo", "weibo"),
                new SixtySecondsHotListSource("zhihu", "zhihu"),
                new DevToSource("ai")
        );
        return new TrendsAggregator(sources, 12, 12);
    }

    private static void printTrends(List<TrendItem> items) {
        if (items.isEmpty()) {
            System.out.println("(暂无可用热点,可能因为网络问题或所有源不可达)\n");
            return;
        }
        System.out.println("═".repeat(72));
        System.out.printf("📰 今日热点 (共 %d 条,已合并去重)%n", items.size());
        System.out.println("═".repeat(72));
        int i = 1;
        for (TrendItem it : items) {
            System.out.printf("%2d. [%s|%d] %s%n", i++, it.source, it.score, it.title);
            if (it.url != null) System.out.println("    " + it.url);
            if (it.summary != null && !it.summary.isBlank()) {
                String s = it.summary.length() > 100 ? it.summary.substring(0, 97) + "..." : it.summary;
                System.out.println("    " + s);
            }
        }
        System.out.println();
    }

    // ===== mode: --suggest (interactive by default; --auto auto-picks #1) ==========

    /**
     * Phase 1 is always cheap: build the creator-history RAG + trends aggregator,
     * run the suggester, print the list.
     *
     * <p>Phase 2 is conditional: if the user picks a number (or {@code --auto} is on
     * and there's at least one suggestion), bootstrap the heavy writing pipeline
     * (viral RAG, MCP, memory, plan) and pipe the chosen topic through it.
     *
     * <p>This lazy split saves ~15s of bootstrap when the user just wants to look at
     * suggestions and walk away.
     */
    private static void runSuggest(String apiKey, CreatorProfile profile, boolean autoPickFirst)
            throws Exception {
        long t0 = System.currentTimeMillis();
        Knowledge creatorHistory = CreatorPostsKnowledgeBase.build(apiKey);
        TrendsAggregator agg = buildTrendsAggregator();
        System.out.println("⚙  基础设施就绪 (Phase 1, " + (System.currentTimeMillis() - t0) + "ms)\n");

        TopicSuggestionList list = runTopicSuggester(apiKey, profile, agg, creatorHistory);
        printSuggestions(list);

        // ----- decide whether to enter the writing phase ----------------------
        int pickIdx = decidePick(list, autoPickFirst);
        if (pickIdx < 0) {
            System.out.println("\n⏱  Phase 1 总耗时: " + (System.currentTimeMillis() - t0) + "ms");
            System.out.println("(未进入生成阶段)");
            return;
        }

        TopicSuggestion picked = list.suggestions.get(pickIdx);
        System.out.println("\n>>> 选用【" + (pickIdx + 1) + "】号建议进入生成流水线: " + picked.topic + "\n");

        // ----- Phase 2: build heavy infra, then full generate→score pipeline --
        long bootStart = System.currentTimeMillis();
        Knowledge viralKnowledge = ViralNotesKnowledgeBase.build(apiKey);
        Path memFile = Paths.get(System.getProperty("user.home"), ".xhs-scorer", "user-default.json");
        LongTermMemory longMem = new FileBasedLongTermMemory(memFile, profile.creatorId);
        PlanNotebook planNotebook = PlanNotebook.builder().maxSubtasks(8).build();
        McpClientWrapper mcpClient = ComplianceMcpClient.start();
        System.out.println("⚙  基础设施就绪 (Phase 2, " + (System.currentTimeMillis() - bootStart) + "ms)\n");

        try {
            runFullGenerationAndScoring(
                    apiKey, profile, picked.topic, /* HITL auto-approve */ true,
                    viralKnowledge, creatorHistory, longMem, planNotebook, mcpClient);
        } finally {
            try { mcpClient.close(); } catch (Exception ignore) {}
        }
        System.out.println("⏱  端到端总耗时: " + (System.currentTimeMillis() - t0) + "ms");
    }

    private static TopicSuggestionList runTopicSuggester(
            String apiKey,
            CreatorProfile profile,
            TrendsAggregator agg,
            Knowledge creatorHistory) throws Exception {
        ReActAgent suggester = TopicSuggesterAgents
                .createTopicSuggester(apiKey, profile, agg, creatorHistory);
        Msg input = userMsg("请根据今天的热点为博主出 3-5 条选题建议。");
        Msg out = suggester.call(input, TopicSuggestionList.class).block(Duration.ofMinutes(4));
        return parse(textOf(out), TopicSuggestionList.class);
    }

    /**
     * @return 0-based index into {@code list.suggestions} of the chosen suggestion,
     *         or {@code -1} if the user opted out (or the list is empty).
     */
    private static int decidePick(TopicSuggestionList list, boolean autoPickFirst) {
        if (list.suggestions == null || list.suggestions.isEmpty()) {
            System.err.println("⚠️  没有可用选题,Phase 2 跳过。");
            return -1;
        }
        if (autoPickFirst) {
            System.out.println("(--auto: 自动选用【1】号建议)");
            return 0;
        }
        int n = list.suggestions.size();
        System.out.print(">>> 选哪一条进入生成?  输入 [1-" + n + "] 写, 输入 q 或回车退出: ");
        System.out.flush();
        try {
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));
            String line = br.readLine();
            if (line == null) return -1;
            String s = line.trim();
            if (s.isEmpty() || s.equalsIgnoreCase("q")) return -1;
            int pick = Integer.parseInt(s);
            if (pick < 1 || pick > n) {
                System.err.println("⚠️  超出范围,跳过生成阶段。");
                return -1;
            }
            return pick - 1;
        } catch (NumberFormatException nfe) {
            System.err.println("⚠️  无法解析数字,跳过生成阶段。");
            return -1;
        } catch (Exception e) {
            System.err.println("⚠️  读取输入失败: " + e.getMessage() + ",跳过生成阶段。");
            return -1;
        }
    }

    private static void printSuggestions(TopicSuggestionList list) throws Exception {
        System.out.println("\n" + "═".repeat(72));
        System.out.println("🎯 今日选题建议");
        System.out.println("═".repeat(72));
        if (list.overallVibe != null && !list.overallVibe.isBlank()) {
            System.out.println("整体调性: " + list.overallVibe);
            System.out.println();
        }
        if (list.suggestions == null || list.suggestions.isEmpty()) {
            System.out.println("(没有合适的选题——可能今天热点都不在博主赛道,建议手动 --generate)\n");
            return;
        }
        int i = 1;
        for (TopicSuggestion s : list.suggestions) {
            System.out.printf("【%d】[预期爆款分 %d/100]  %s%n", i++, s.expectedViralScore, s.topic);
            System.out.println("    标题: " + s.suggestedTitle);
            System.out.println("    切入: " + s.angle);
            System.out.println("    受众: " + s.targetSubgroup + "   套路: " + s.winningPatternUsed);
            System.out.println("    来源: " + s.sourceHotItem);
            if (s.sourceUrl != null && !s.sourceUrl.isBlank()) {
                System.out.println("          " + s.sourceUrl);
            }
            System.out.println();
        }
        System.out.println("📦 完整 TopicSuggestionList JSON:");
        System.out.println(JSON.writeValueAsString(list));
    }

    // ===== mode: --generate =======================================================

    private static void runGenerate(
            String apiKey, CreatorProfile profile, String topic, boolean autoApprove) throws Exception {
        long t0 = System.currentTimeMillis();
        Knowledge viralKnowledge = ViralNotesKnowledgeBase.build(apiKey);
        Knowledge creatorHistory = CreatorPostsKnowledgeBase.build(apiKey);
        Path memFile = Paths.get(System.getProperty("user.home"), ".xhs-scorer", "user-default.json");
        LongTermMemory longMem = new FileBasedLongTermMemory(memFile, profile.creatorId);
        PlanNotebook planNotebook = PlanNotebook.builder().maxSubtasks(8).build();
        McpClientWrapper mcpClient = ComplianceMcpClient.start();
        System.out.println("⚙  基础设施就绪 (" + (System.currentTimeMillis() - t0) + "ms)\n");

        try {
            runFullGenerationAndScoring(
                    apiKey, profile, topic, autoApprove,
                    viralKnowledge, creatorHistory, longMem, planNotebook, mcpClient);
        } finally {
            try { mcpClient.close(); } catch (Exception ignore) {}
        }
    }

    // ===== mode: --score ==========================================================

    private static void runScore(
            String apiKey, CreatorProfile profile, XhsPost post, boolean autoApprove) throws Exception {
        long t0 = System.currentTimeMillis();
        Knowledge viralKnowledge = ViralNotesKnowledgeBase.build(apiKey);
        Path memFile = Paths.get(System.getProperty("user.home"), ".xhs-scorer", "user-default.json");
        LongTermMemory longMem = new FileBasedLongTermMemory(memFile, profile.creatorId);
        PlanNotebook planNotebook = PlanNotebook.builder().maxSubtasks(8).build();
        McpClientWrapper mcpClient = ComplianceMcpClient.start();
        System.out.println("⚙  基础设施就绪 (" + (System.currentTimeMillis() - t0) + "ms)\n");

        try {
            long startRun = System.currentTimeMillis();
            ScoreReport report = runScoringPipeline(
                    apiKey, profile, post, autoApprove,
                    viralKnowledge, longMem, planNotebook, mcpClient);
            printReport(report, System.currentTimeMillis() - startRun);
        } finally {
            try { mcpClient.close(); } catch (Exception ignore) {}
        }
    }

    // ===== generate-then-score: shared body for --generate and --suggest-and-write

    private static void runFullGenerationAndScoring(
            String apiKey,
            CreatorProfile profile,
            String topic,
            boolean autoApprove,
            Knowledge viralKnowledge,
            Knowledge creatorHistory,
            LongTermMemory longMem,
            PlanNotebook planNotebook,
            McpClientWrapper mcpClient) throws Exception {
        long startRun = System.currentTimeMillis();
        System.out.println("📝 创作话题: " + topic + "\n");

        ReActAgent generator = GenerationAgents.createGenerator(apiKey, profile, creatorHistory);
        Msg genInput = userMsg("""
                请基于这个话题为博主生成一篇符合调性的小红书初稿:

                【话题】
                %s
                """.formatted(topic));
        Msg draftMsg = generator.call(genInput, PostDraft.class).block(Duration.ofMinutes(4));
        PostDraft draft = parse(textOf(draftMsg), PostDraft.class);
        printDraft(draft);

        ScoreReport report = runScoringPipeline(
                apiKey, profile, draft.toXhsPost(), autoApprove,
                viralKnowledge, longMem, planNotebook, mcpClient);
        printReport(report, System.currentTimeMillis() - startRun);
    }

    // ===== the 7-stage scoring pipeline (reused by 3 modes) =======================

    private static ScoreReport runScoringPipeline(
            String apiKey,
            CreatorProfile profile,
            XhsPost post,
            boolean autoApprove,
            Knowledge viralKnowledge,
            LongTermMemory longMem,
            PlanNotebook planNotebook,
            McpClientWrapper mcpClient) throws Exception {
        ReActAgent planner    = ScoringAgents.createPlanner(apiKey, planNotebook);
        ReActAgent retriever  = ScoringAgents.createRetriever(apiKey, viralKnowledge, profile);
        ReActAgent scorer     = ScoringAgents.createScorer(apiKey, profile);
        ReActAgent compliance = ScoringAgents.createCompliance(apiKey, mcpClient, autoApprove);
        ReActAgent rewriter   = ScoringAgents.createRewriter(apiKey, profile);
        ReActAgent memorizer  = ScoringAgents.createMemorizer(apiKey, longMem);
        ReActAgent reporter   = ScoringAgents.createReporter(apiKey, profile);

        System.out.println("📝 待评估文案:");
        System.out.println("─".repeat(70));
        System.out.println(post.prettyPrint());
        System.out.println("─".repeat(70) + "\n");

        // 1. Planner
        Msg postMsg = userMsg("【待评估文案】\n" + post.prettyPrint());
        planner.call(postMsg).block(Duration.ofMinutes(3));

        // 2. Retriever
        Msg retrieverInput = userMsg(
                "请从爆款笔记库召回与下面文案最相似的 3 条:\n\n" + post.prettyPrint());
        Msg retrievedMsg = retriever.call(retrieverInput).block(Duration.ofMinutes(3));
        String retrievedText = textOf(retrievedMsg);

        // 3. Scorer
        Msg scorerInput = userMsg("""
                【原始文案】
                %s

                【RAG 召回参考】
                %s
                """.formatted(post.prettyPrint(), retrievedText));
        Msg scoreCardMsg = scorer.call(scorerInput, ScoreCard.class).block(Duration.ofMinutes(3));
        ScoreCard scoreCard = parse(textOf(scoreCardMsg), ScoreCard.class);
        String scoreCardJson = JSON.writeValueAsString(scoreCard);

        // 4. Compliance
        Msg complianceInput = userMsg(
                "请通过 MCP 工具检查以下文案的合规性:\n\n" + post.prettyPrint());
        Msg complianceMsg = compliance.call(complianceInput).block(Duration.ofMinutes(3));
        String complianceText = textOf(complianceMsg);

        // 5. Rewriter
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

        // 6. Memorizer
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

        // 7. Reporter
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
        return parse(textOf(reportMsg), ScoreReport.class);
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
        String trimmed = text == null ? "" : text.trim();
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
                body = body + "\n" + trimmed;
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
                ║   AgentScope Java Demo - 小红书博主助手 (Xhs Creator Studio)          ║
                ║                                                                      ║
                ║   --score              : 评分流水线                                   ║
                ║   --generate "话题"    : 基于画像生成 + 评分                          ║
                ║   --trends             : 仅拉今天 AI/编程热点(5 个源,无 LLM)         ║
                ║   --suggest            : 热点 × 画像 → 选题, 交互式选 # 进生成流水线  ║
                ║   --suggest --auto     : 同上,自动选 #1                              ║
                ║                                                                      ║
                ║   能力:ReAct · PlanNotebook · Structured Output × 4 · 双 RAG ·       ║
                ║         Long-term Memory · MCP · Hook · 自定义 @Tool × 5             ║
                ╚══════════════════════════════════════════════════════════════════════╝
                """);
    }

    private static void printProfileHeader(CreatorProfile profile) {
        System.out.println("👤 已加载博主画像: " + profile.displayName
                + " (id=" + profile.creatorId + ")");
        System.out.println("   定位: " + profile.positioning.oneLinePitch);
        System.out.println();
    }

    private static void printDraft(PostDraft draft) {
        System.out.println("\n" + "═".repeat(70));
        System.out.println("🎨 Generator 初稿");
        System.out.println("═".repeat(70));
        System.out.println("目标子受众: " + draft.targetSubgroup);
        System.out.println("采用套路:   " + draft.winningPatternUsed);
        System.out.println("开头钩子:   " + draft.openingHookReason);
        System.out.println("结尾 CTA:   " + draft.closingCta);
        System.out.println("─".repeat(70));
    }

    private static void printReport(ScoreReport report, long elapsedMs) throws Exception {
        System.out.println("\n" + "═".repeat(70));
        System.out.println("📊 最终评估报告");
        System.out.println("═".repeat(70));
        System.out.println("原始标题: " + report.originalTitle);
        System.out.println();
        if (report.scoreCard != null) {
            System.out.printf("分数明细 (满分70):  标题%d  人设%d  痛点%d  视觉%d  钩子%d  合规%d  契合%d%n",
                    report.scoreCard.titleScore, report.scoreCard.personaScore,
                    report.scoreCard.painPointScore, report.scoreCard.visualScore,
                    report.scoreCard.hookScore, report.scoreCard.complianceScore,
                    report.scoreCard.personaFitScore);
        }
        System.out.println("总分: " + report.totalScore + " / 70   爆款概率: " + report.viralProbability + "%");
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
            for (String t : report.recommendedTags) {
                String clean = t == null ? "" : t.replaceFirst("^#+", "").trim();
                if (!clean.isEmpty()) tagsLine.append('#').append(clean).append(' ');
            }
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
