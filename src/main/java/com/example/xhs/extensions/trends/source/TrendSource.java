package com.example.xhs.extensions.trends.source;

import com.example.xhs.extensions.trends.TrendItem;
import java.util.List;

/**
 * Contract for any "where is the heat right now?" data source.
 *
 * <p>Implementations should:
 * <ul>
 *   <li>Be self-contained network-wise (HTTP only, no auth except API key supplied via ctor).</li>
 *   <li>Bound their wall-clock budget — {@link com.example.xhs.extensions.trends.TrendsAggregator}
 *       will race them in parallel and pick whoever returns first.</li>
 *   <li>Never throw; return an empty list on transient failures so a flaky upstream
 *       doesn't poison the whole suggestion run.</li>
 * </ul>
 */
public interface TrendSource {

    /** Logical id (matches {@link TrendItem#source}). */
    String name();

    /** Pull at most {@code limit} freshest items. Implementations may return fewer. */
    List<TrendItem> fetch(int limit);
}
