package com.example.xhs.extensions.trends;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * Wrapper around a list of {@link TopicSuggestion}s.
 *
 * <p>Structured Output in AgentScope coerces to a top-level JSON <em>object</em>,
 * not a bare array — so we wrap with one named field.
 */
public class TopicSuggestionList {

    @JsonProperty(required = true)
    @JsonPropertyDescription("3-5 个排好序的选题建议,排序按 expectedViralScore 降序。")
    public List<TopicSuggestion> suggestions;

    @JsonProperty(required = false)
    @JsonPropertyDescription("一句话总结今天热点的整体调性,例如 'AI Agent 工具集中爆发,适合做工具向干货'")
    public String overallVibe;
}
