package com.example.xhs.extensions.trends;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * One topic suggestion produced by the {@code TopicSuggesterAgent}.
 *
 * <p>Each suggestion is a <em>concrete actionable proposal</em>: title-ready,
 * angle-explained, source-citable. The agent typically returns 3–5 of these
 * via {@link TopicSuggestionList}.
 */
public class TopicSuggestion {

    @JsonProperty(required = true)
    @JsonPropertyDescription("用博主语气重述后的话题(一句话,12-25 字)。例如 'OpenAI o4 发布,字节算法岗 JD 会改吗?'")
    public String topic;

    @JsonProperty(required = true)
    @JsonPropertyDescription("可直接发布的小红书标题(带 1-2 个 emoji,80 字内,命中博主标题公式至少一条)")
    public String suggestedTitle;

    @JsonProperty(required = true)
    @JsonPropertyDescription("切入角度(一句话,讲为什么这个话题用这个角度对当前博主受众最有效)")
    public String angle;

    @JsonProperty(required = true)
    @JsonPropertyDescription("主要瞄准博主哪个子受众群体(例如 '在校求职党')")
    public String targetSubgroup;

    @JsonProperty(required = true)
    @JsonPropertyDescription("采用了哪条博主的标题公式或钩子手法(简短一句话引述)")
    public String winningPatternUsed;

    @JsonProperty(required = true)
    @JsonPropertyDescription("灵感来源热点的标题(从 get_today_trends 返回中挑出来的,可被追溯)")
    public String sourceHotItem;

    @JsonProperty(required = true)
    @JsonPropertyDescription("灵感来源热点的 URL(从 get_today_trends 返回的 url 字段;若无则留空字符串)")
    public String sourceUrl;

    @JsonProperty(required = true)
    @JsonPropertyDescription("综合预估爆款分,0-100。考虑 [热点热度 × 受众契合度 × 博主历史套路命中数] 三个因子。")
    public int expectedViralScore;
}
