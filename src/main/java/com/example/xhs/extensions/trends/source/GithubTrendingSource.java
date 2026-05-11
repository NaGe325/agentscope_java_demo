package com.example.xhs.extensions.trends.source;

import com.example.xhs.extensions.trends.TrendItem;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scrapes <a href="https://github.com/trending">github.com/trending</a> for today's
 * fastest-growing repos.
 *
 * <p>GitHub does not expose a {@code /trending} API. The page is server-rendered HTML
 * and structurally very stable, so a thin regex pull is reliable enough for a demo.
 * We parse two pieces per repo:
 * <ul>
 *   <li>{@code <h2 class="h3 lh-condensed"> ... owner/repo</a></h2>}</li>
 *   <li>{@code <span class="d-inline-block float-sm-right">N stars today</span>}</li>
 * </ul>
 *
 * <p>If GitHub ever ships a real API, replace the body of {@link #fetch(int)}; everything
 * else (interface, aggregator wiring, agent prompts) is unaffected.
 */
public class GithubTrendingSource implements TrendSource {

    private static final Pattern REPO = Pattern.compile(
            "<h2[^>]*class=\"h3 lh-condensed\"[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"",
            Pattern.DOTALL);
    private static final Pattern DESC = Pattern.compile(
            "<p[^>]*class=\"col-9 color-fg-muted my-1 pr-4\"[^>]*>\\s*([\\s\\S]*?)\\s*</p>");
    private static final Pattern TODAY = Pattern.compile(
            "<span[^>]*class=\"d-inline-block float-sm-right\"[^>]*>\\s*([0-9,]+) stars today\\s*</span>");

    private final HttpClient http;
    private final String language;

    public GithubTrendingSource() { this(null); }

    public GithubTrendingSource(String language) {
        this.language = language;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String name() {
        return "github_trending";
    }

    @Override
    public List<TrendItem> fetch(int limit) {
        try {
            String url = "https://github.com/trending"
                    + (language == null ? "" : "/" + language)
                    + "?since=daily";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent",
                            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                                    + "(KHTML, like Gecko) Chrome/128.0 Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return List.of();

            String body = resp.body();
            List<TrendItem> out = new ArrayList<>();
            Matcher repoM = REPO.matcher(body);
            // Split per-repo block so each pattern matches inside its own slice.
            int prev = 0;
            List<int[]> ranges = new ArrayList<>();
            while (repoM.find()) {
                if (!ranges.isEmpty()) {
                    int[] last = ranges.get(ranges.size() - 1);
                    last[1] = repoM.start();
                }
                ranges.add(new int[]{repoM.start(), body.length()});
                prev = repoM.start();
            }
            if (ranges.isEmpty()) return List.of();

            // GH ships HTML revisions that occasionally break the "N stars today" selector.
            // Fall back to a synthetic position-based score so the aggregator still ranks
            // top-of-trending higher than tail-of-trending, regardless of star-count parsing.
            int rank = 0;
            for (int[] r : ranges) {
                String slice = body.substring(r[0], r[1]);
                Matcher h = REPO.matcher(slice);
                if (!h.find()) continue;
                String href = h.group(1).trim();        // /owner/repo
                String repoName = href.startsWith("/") ? href.substring(1) : href;

                String description = null;
                Matcher d = DESC.matcher(slice);
                if (d.find()) {
                    description = d.group(1)
                            .replaceAll("\\s+", " ")
                            .replaceAll("<[^>]+>", "")
                            .trim();
                }

                int starsToday = 0;
                Matcher t = TODAY.matcher(slice);
                if (t.find()) {
                    starsToday = Integer.parseInt(t.group(1).replace(",", ""));
                }
                int score = starsToday > 0 ? starsToday : Math.max(1, 30 - rank);
                rank++;

                out.add(new TrendItem(
                        name(),
                        repoName,
                        "https://github.com" + href,
                        score,
                        description));
                if (out.size() >= limit) break;
            }
            return out;
        } catch (Exception e) {
            System.err.println("[trends/gh] fetch 失败: " + e.getMessage());
            return List.of();
        }
    }
}
