package com.example.xhs.extensions.trends;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Objects;

/**
 * One raw signal from any {@link com.example.xhs.extensions.trends.source.TrendSource}.
 *
 * <p>Deliberately flat / source-agnostic so the {@link TrendsAggregator} can
 * de-duplicate and rank across heterogeneous origins (HackerNews threads,
 * GitHub trending repos, Weibo hot search, …) without each ranking layer
 * needing to know which one is which.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TrendItem {

    /** Logical source identifier, e.g. {@code "hackernews"} or {@code "github_trending"}. */
    public String source;

    /** Headline / title / repo name. */
    public String title;

    /** Permalink back to the original item — used so the suggester can cite. */
    public String url;

    /** Numeric heat signal in the source's native units (HN points, GH stars/day, …). */
    public int score;

    /** Optional one-line summary or description. */
    public String summary;

    public TrendItem() {}

    public TrendItem(String source, String title, String url, int score, String summary) {
        this.source = source;
        this.title = title;
        this.url = url;
        this.score = score;
        this.summary = summary;
    }

    /** Used by {@link TrendsAggregator} for cross-source de-duplication. */
    public String dedupKey() {
        // Collapse whitespace and lower-case; titles from different sources for the same news
        // are usually paraphrases, but exact-equal titles are common enough to catch many dupes.
        if (title == null) return "";
        return title.toLowerCase().replaceAll("\\s+", " ").trim();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TrendItem t)) return false;
        return Objects.equals(dedupKey(), t.dedupKey());
    }

    @Override
    public int hashCode() {
        return Objects.hash(dedupKey());
    }

    @Override
    public String toString() {
        return "[" + source + "|" + score + "] " + title + (url == null ? "" : "  " + url);
    }
}
