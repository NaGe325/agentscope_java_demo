package com.example.xhs.extensions.trends;

import com.example.xhs.extensions.trends.source.TrendSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Race a fixed set of {@link TrendSource}s in parallel, merge their results,
 * de-duplicate on {@link TrendItem#dedupKey()}, and rank by raw score.
 *
 * <p>Wall-clock budget is bounded so a slow source can't stall the whole suggestion
 * run — whichever sources don't respond in {@code overallTimeoutSeconds} contribute
 * an empty list and the aggregator returns whatever finished.
 */
public class TrendsAggregator {

    private final List<TrendSource> sources;
    private final int perSourceLimit;
    private final int overallTimeoutSeconds;

    public TrendsAggregator(List<TrendSource> sources, int perSourceLimit, int overallTimeoutSeconds) {
        this.sources = sources;
        this.perSourceLimit = perSourceLimit;
        this.overallTimeoutSeconds = overallTimeoutSeconds;
    }

    public List<TrendItem> fetchAll() {
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, sources.size()));
        try {
            List<CompletableFuture<List<TrendItem>>> futures = new ArrayList<>();
            for (TrendSource s : sources) {
                futures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        return s.fetch(perSourceLimit);
                    } catch (Throwable t) {
                        System.err.println("[trends] source " + s.name() + " threw: " + t.getMessage());
                        return List.<TrendItem>of();
                    }
                }, pool));
            }

            try {
                CompletableFuture
                        .allOf(futures.toArray(new CompletableFuture[0]))
                        .get(overallTimeoutSeconds, TimeUnit.SECONDS);
            } catch (TimeoutException te) {
                System.err.println("[trends] 全局超时 " + overallTimeoutSeconds
                        + "s, 仅使用已返回的源");
            } catch (Exception ignore) {}

            LinkedHashMap<String, TrendItem> deduped = new LinkedHashMap<>();
            for (CompletableFuture<List<TrendItem>> f : futures) {
                if (!f.isDone()) continue;
                try {
                    for (TrendItem it : f.getNow(List.of())) {
                        if (it == null || it.title == null || it.title.isBlank()) continue;
                        deduped.putIfAbsent(it.dedupKey(), it);
                    }
                } catch (Exception ignore) {}
            }

            List<TrendItem> merged = new ArrayList<>(deduped.values());
            merged.sort(Comparator.comparingInt((TrendItem t) -> t.score).reversed());
            return merged;
        } finally {
            pool.shutdownNow();
        }
    }
}
