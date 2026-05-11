package com.example.xhs.extensions.trends.source;

import com.example.xhs.extensions.trends.TrendItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Pulls today's hot threads from <a href="https://news.ycombinator.com">Hacker News</a>
 * via the official Firebase API (no auth, no rate limit in practice).
 *
 * <ul>
 *   <li>{@code GET https://hacker-news.firebaseio.com/v0/topstories.json} → array of IDs</li>
 *   <li>{@code GET https://hacker-news.firebaseio.com/v0/item/{id}.json} → {title, url, score, by, ...}</li>
 * </ul>
 *
 * <p>For AI-focused creators we additionally filter on a hand-curated keyword list so we
 * don't waste the suggester's tokens on Bitcoin and JS framework drama.
 */
public class HackerNewsSource implements TrendSource {

    private static final String TOP_URL = "https://hacker-news.firebaseio.com/v0/topstories.json";
    private static final String ITEM_FMT = "https://hacker-news.firebaseio.com/v0/item/%d.json";

    private static final List<String> AI_KEYWORDS = List.of(
            "ai", "llm", "gpt", "openai", "anthropic", "claude", "gemini", "qwen",
            "llama", "mistral", "model", "agent", "mcp", "cursor", "copilot",
            "transformer", "diffusion", "rag", "embedding", "fine-tun", "rlhf",
            "neural", "deep learning", "machine learning", "ml ", "inference",
            "huggingface", "deepseek", "ollama", "vllm", "langchain", "kaggle",
            "nvidia", "tpu", "gpu", "context window", "tokeniz");

    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public HackerNewsSource() {
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String name() {
        return "hackernews";
    }

    @Override
    public List<TrendItem> fetch(int limit) {
        try {
            // Step 1: pull the top story IDs.
            HttpRequest topReq = HttpRequest.newBuilder(URI.create(TOP_URL))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> topResp = http.send(topReq, HttpResponse.BodyHandlers.ofString());
            if (topResp.statusCode() != 200) return List.of();
            JsonNode ids = mapper.readTree(topResp.body());

            // Probe ~50 stories to catch enough AI-flavoured ones after filtering.
            int probe = Math.min(50, ids.size());
            List<CompletableFuture<TrendItem>> futures = new ArrayList<>(probe);
            for (int i = 0; i < probe; i++) {
                long id = ids.get(i).asLong();
                futures.add(fetchItemAsync(id));
            }

            // Wait for everyone, drop nulls (transient failures), keep AI-tagged.
            return futures.stream()
                    .map(f -> {
                        try { return f.get(8, java.util.concurrent.TimeUnit.SECONDS); }
                        catch (Exception e) { return null; }
                    })
                    .filter(java.util.Objects::nonNull)
                    .filter(this::looksAiRelated)
                    .sorted((a, b) -> Integer.compare(b.score, a.score))
                    .limit(limit)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            System.err.println("[trends/hn] fetch 失败: " + e.getMessage());
            return List.of();
        }
    }

    private CompletableFuture<TrendItem> fetchItemAsync(long id) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(String.format(ITEM_FMT, id)))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenApply(resp -> {
                    if (resp.statusCode() != 200) return null;
                    try {
                        JsonNode n = mapper.readTree(resp.body());
                        if (n.isMissingNode() || n.isNull()) return null;
                        String type = n.path("type").asText("");
                        if (!"story".equals(type)) return null; // skip jobs / polls / asks-without-url
                        String title = n.path("title").asText("");
                        String url = n.hasNonNull("url")
                                ? n.path("url").asText()
                                : "https://news.ycombinator.com/item?id=" + id;
                        int score = n.path("score").asInt(0);
                        return new TrendItem(name(), title, url, score, null);
                    } catch (Exception e) {
                        return null;
                    }
                })
                .exceptionally(t -> null);
    }

    private boolean looksAiRelated(TrendItem it) {
        if (it == null || it.title == null) return false;
        String t = it.title.toLowerCase();
        for (String k : AI_KEYWORDS) {
            if (t.contains(k)) return true;
        }
        return false;
    }
}
