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

/**
 * Pulls today's most-reacted-to AI articles from <a href="https://dev.to">DEV.to</a>
 * via the official <a href="https://developers.forem.com/api/v1#tag/articles">Forem API</a>.
 *
 * <p>Free, no auth required, very stable. The {@code top} parameter restricts to the
 * past N days; we use {@code top=1} for daily heat.
 *
 * <p>Strong signal for "what practical AI dev content is resonating in English right now",
 * which is highly relevant for an AI/CS creator targeting CN程序员受众 (a lot of cross-pollination).
 */
public class DevToSource implements TrendSource {

    private final String tag;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public DevToSource() { this("ai"); }

    public DevToSource(String tag) {
        this.tag = tag;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String name() {
        return "devto";
    }

    @Override
    public List<TrendItem> fetch(int limit) {
        try {
            String url = "https://dev.to/api/articles?tag=" + tag
                    + "&top=1&per_page=" + Math.min(30, limit * 2);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .header("User-Agent", "agentscope-java-demo/1.0")
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return List.of();

            JsonNode root = mapper.readTree(resp.body());
            if (!root.isArray()) return List.of();

            List<TrendItem> out = new ArrayList<>();
            for (JsonNode n : root) {
                if (out.size() >= limit) break;
                String title = n.path("title").asText("");
                if (title.isBlank()) continue;
                String permalink = n.path("url").asText("");
                int score = n.path("positive_reactions_count").asInt(0);
                String description = n.path("description").asText("");

                out.add(new TrendItem(
                        name(),
                        title,
                        permalink.isBlank() ? null : permalink,
                        score,
                        description.isBlank() ? null : description));
            }
            return out;
        } catch (Exception e) {
            System.err.println("[trends/devto] fetch 失败: " + e.getMessage());
            return List.of();
        }
    }
}
