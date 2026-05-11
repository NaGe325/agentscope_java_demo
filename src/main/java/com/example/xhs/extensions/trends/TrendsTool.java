package com.example.xhs.extensions.trends;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.util.List;

/**
 * Exposes the {@link TrendsAggregator} to ReAct agents as two narrow tools.
 *
 * <p>Why two tools rather than one — because LLMs benefit from explicit semantic
 * separation: {@code get_ai_trends} signals "I want news/threads", whereas
 * {@code get_github_trending} signals "I want hot repos". The underlying aggregator
 * is the same; the tool ID is a hint to the LLM about which slice it should ask for.
 */
public class TrendsTool {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final TrendsAggregator aggregator;

    public TrendsTool(TrendsAggregator aggregator) {
        this.aggregator = aggregator;
    }

    @Tool(
            name = "get_today_trends",
            description = "获取今天 AI/编程/科技领域的最新热点(综合 HackerNews 高赞讨论 + GitHub Trending 当日明星仓库)。"
                    + "返回 JSON 数组,每条含 source/title/url/score/summary。"
                    + "用于:\n"
                    + " - 在'我不知道发什么'时拉外部信号\n"
                    + " - 给 Topic Suggester 交叉博主画像做选题\n"
                    + " - 检测是否有突发新闻配得上单独成文(score 极高的项)"
    )
    public String getTodayTrends(
            @ToolParam(name = "limit",
                    description = "最多返回多少条(默认 12,上限 30)",
                    required = false) Integer limit) {
        int cap = (limit == null || limit <= 0) ? 12 : Math.min(30, limit);
        List<TrendItem> items = aggregator.fetchAll();
        if (items.size() > cap) items = items.subList(0, cap);
        try {
            return JSON.writeValueAsString(items);
        } catch (Exception e) {
            return "[]";
        }
    }
}
