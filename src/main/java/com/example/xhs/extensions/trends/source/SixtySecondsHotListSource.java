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
 * Generic Chinese hot-list source backed by the open-source
 * <a href="https://github.com/vikiboss/60s">60s</a> public API at
 * {@code https://60s.viki.moe/v2/{platform}} — covers weibo / zhihu / baidu /
 * bili / douyin / toutiao / 36kr and more.
 *
 * <p>Two response shapes are normalised here:
 * <ul>
 *   <li>Weibo-style: items have {@code hot_value} (numeric)</li>
 *   <li>Zhihu-style: items have {@code hot_value_desc} (e.g. {@code "1729 万热度"})</li>
 * </ul>
 *
 * <p>The platform short-name passed in {@code shortName} is what shows up as
 * {@link TrendItem#source}, so an LLM downstream sees clean labels like
 * {@code weibo} / {@code zhihu} rather than {@code 60s_weibo}.
 *
 * <p>NOTE: 60s.viki.moe is a free community deployment with a published sunset
 * notice (Deno Deploy Classic shutdown). For production, self-host the open-source
 * project — the API contract stays identical.
 */
public class SixtySecondsHotListSource implements TrendSource {

    private static final String BASE = "https://60s.viki.moe/v2/";

    private final String platform;
    private final String shortName;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public SixtySecondsHotListSource(String platform, String shortName) {
        this.platform = platform;
        this.shortName = shortName;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String name() {
        return shortName;
    }

    @Override
    public List<TrendItem> fetch(int limit) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + platform))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .header("User-Agent", "agentscope-java-demo/1.0")
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return List.of();

            JsonNode root = mapper.readTree(resp.body());
            if (root.path("code").asInt(0) != 200) return List.of();
            JsonNode data = root.path("data");
            if (!data.isArray()) return List.of();

            List<TrendItem> out = new ArrayList<>();
            int rank = 0;
            for (JsonNode n : data) {
                if (out.size() >= limit) break;
                String title = n.path("title").asText("");
                if (title.isBlank()) continue;

                String link = firstNonBlank(
                        n.path("link").asText(""),
                        n.path("url").asText(""));
                String desc = firstNonBlank(
                        n.path("detail").asText(""),
                        n.path("desc").asText(""));

                int score = resolveHeat(n);
                // If we couldn't parse heat at all, fall back to position so top items still rank.
                if (score <= 0) score = Math.max(1, 100 - rank);
                rank++;

                out.add(new TrendItem(
                        shortName,
                        title.trim(),
                        link.isBlank() ? null : link,
                        score,
                        desc.isBlank() ? null : truncate(desc, 200)));
            }
            return out;
        } catch (Exception e) {
            String msg = e.getMessage();
            System.err.println("[trends/" + shortName + "] fetch 失败: "
                    + (msg == null ? e.getClass().getSimpleName() : msg));
            return List.of();
        }
    }

    private static int resolveHeat(JsonNode n) {
        if (n.has("hot_value") && n.path("hot_value").isNumber()) {
            return (int) Math.min(Integer.MAX_VALUE, n.path("hot_value").asLong());
        }
        return parseChineseHeat(n.path("hot_value_desc").asText(""));
    }

    /**
     * Parse strings like {@code "1729 万热度"} / {@code "1.5亿"} / {@code "458"} into an integer.
     * Best-effort: returns 0 if the input is unparseable so the caller can fall back to position.
     */
    private static int parseChineseHeat(String raw) {
        if (raw == null) return 0;
        // Drop any trailing words like "热度", "万人参与", etc — keep only number + 万/亿/k.
        String s = raw.trim().replaceAll("[,，\\s]", "").replaceAll("热度|参与|讨论", "");
        if (s.isEmpty()) return 0;
        try {
            double multiplier = 1.0;
            if (s.endsWith("万")) { multiplier = 10_000; s = s.substring(0, s.length() - 1); }
            else if (s.endsWith("亿")) { multiplier = 100_000_000; s = s.substring(0, s.length() - 1); }
            else if (s.endsWith("k") || s.endsWith("K")) { multiplier = 1_000; s = s.substring(0, s.length() - 1); }
            // Strip residual non-numeric trailing chars.
            int cut = s.length();
            while (cut > 0 && !Character.isDigit(s.charAt(cut - 1)) && s.charAt(cut - 1) != '.') cut--;
            if (cut == 0) return 0;
            return (int) Math.min(Integer.MAX_VALUE, Double.parseDouble(s.substring(0, cut)) * multiplier);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        return b == null ? "" : b;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
