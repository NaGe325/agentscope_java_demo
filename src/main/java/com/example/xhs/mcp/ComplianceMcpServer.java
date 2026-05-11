package com.example.xhs.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.json.jackson.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * Standalone Java process that exposes a single MCP tool over stdio:
 * {@code check_banned_words(text) -> {hits: [...], risk_level: "...", verdict: "..."}}.
 *
 * <p>This is an actual cross-process MCP server — the main {@code XhsScorerApplication}
 * spawns it as a child process via {@code McpClientBuilder.stdioTransport("java", ...)}.
 * It demonstrates how AgentScope agents can plug into any MCP server (third-party or
 * homegrown) without bespoke integration code.
 *
 * <p><strong>stdout is the MCP protocol channel.</strong> Never write to {@code System.out};
 * all diagnostics go to {@code System.err}.
 */
public class ComplianceMcpServer {

    private static Map<String, BannedCategory> banned;

    public static void main(String[] args) throws Exception {
        banned = loadBannedWords();
        System.err.println("[compliance-mcp] 加载违禁词分类: " + banned.size());

        StdioServerTransportProvider transport =
                new StdioServerTransportProvider(new JacksonMcpJsonMapper(new ObjectMapper()));

        McpSchema.Tool checkTool = McpSchema.Tool.builder()
                .name("check_banned_words")
                .description("扫描文案是否含小红书平台违禁/敏感词,返回命中明细、风险等级与处置建议。")
                .inputSchema(new McpSchema.JsonSchema(
                        "object",
                        Map.of(
                                "text", Map.of(
                                        "type", "string",
                                        "description", "待检查的完整文案,包含标题、正文、标签"
                                )
                        ),
                        List.of("text"),
                        Boolean.FALSE,
                        null,
                        null
                ))
                .build();

        McpServerFeatures.SyncToolSpecification checkSpec =
                McpServerFeatures.SyncToolSpecification.builder()
                        .tool(checkTool)
                        .callHandler((exchange, request) -> handleCheck(request.arguments()))
                        .build();

        McpSyncServer server = McpServer.sync(transport)
                .serverInfo("xhs-compliance-mcp", "1.0.0")
                .instructions("小红书文案合规扫描工具,基于本地违禁词库。")
                .tools(checkSpec)
                .build();

        System.err.println("[compliance-mcp] server ready, 等待 MCP 客户端连接...");

        // Keep the JVM alive until parent closes our stdin (StdioServerTransportProvider
        // handles the protocol loop on background threads).
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.err.println("[compliance-mcp] shutting down");
            server.closeGracefully();
        }));
        new CountDownLatch(1).await();
    }

    private static McpSchema.CallToolResult handleCheck(Map<String, Object> args) {
        Object t = args.get("text");
        String text = t == null ? "" : t.toString();
        List<Map<String, Object>> hits = new ArrayList<>();
        String highestLevel = "none";

        for (Map.Entry<String, BannedCategory> e : banned.entrySet()) {
            BannedCategory cat = e.getValue();
            for (String w : cat.words) {
                if (text.contains(w)) {
                    Map<String, Object> hit = new LinkedHashMap<>();
                    hit.put("word", w);
                    hit.put("category", cat.category);
                    hit.put("level", cat.level);
                    hit.put("reason", cat.reason);
                    hits.add(hit);
                    if (rank(cat.level) > rank(highestLevel)) highestLevel = cat.level;
                }
            }
        }

        String verdict = switch (highestLevel) {
            case "high"   -> "拒绝发布:含高风险违禁词,需立即整改";
            case "medium" -> "建议修改:含中等风险词,可能触发限流";
            case "low"    -> "可发布:仅含低风险敏感词,建议优化口吻";
            default       -> "通过:未命中任何违禁词";
        };

        Map<String, Object> structured = new LinkedHashMap<>();
        structured.put("hit_count", hits.size());
        structured.put("risk_level", highestLevel);
        structured.put("verdict", verdict);
        structured.put("hits", hits);

        try {
            String json = new ObjectMapper().writeValueAsString(structured);
            return McpSchema.CallToolResult.builder()
                    .addTextContent(json)
                    .isError(Boolean.FALSE)
                    .build();
        } catch (Exception ex) {
            return McpSchema.CallToolResult.builder()
                    .addTextContent("{\"error\":\"" + ex.getMessage() + "\"}")
                    .isError(Boolean.TRUE)
                    .build();
        }
    }

    private static int rank(String level) {
        return switch (level) {
            case "high" -> 3;
            case "medium" -> 2;
            case "low" -> 1;
            default -> 0;
        };
    }

    private static Map<String, BannedCategory> loadBannedWords() throws Exception {
        try (InputStream in = ComplianceMcpServer.class.getResourceAsStream("/banned_words.json")) {
            if (in == null) throw new IllegalStateException("banned_words.json 不在 classpath 上");
            JsonNode root = new ObjectMapper().readTree(in);
            Map<String, BannedCategory> out = new LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> it = root.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                JsonNode v = e.getValue();
                BannedCategory cat = new BannedCategory();
                cat.level = v.path("level").asText();
                cat.category = v.path("category").asText();
                cat.reason = v.path("reason").asText();
                cat.words = new ArrayList<>();
                for (JsonNode w : v.withArray("words")) cat.words.add(w.asText());
                out.put(e.getKey(), cat);
            }
            return out;
        }
    }

    private static class BannedCategory {
        String level;
        String category;
        String reason;
        List<String> words;
    }
}
