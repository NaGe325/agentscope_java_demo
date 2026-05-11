package com.example.xhs.extensions.scoring;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * Final structured report produced by the Reporter agent.
 *
 * <p>Second use of structured-output in the pipeline: {@link ScoreCard} captures only
 * the raw quantitative judgement; this aggregates everything (compliance, rewrite,
 * retrieved references) into a single deliverable.
 */
public class ScoreReport {

    @JsonProperty(required = true)
    @JsonPropertyDescription("原始文案标题")
    public String originalTitle;

    @JsonProperty(required = true)
    @JsonPropertyDescription("七维度评分")
    public ScoreCard scoreCard;

    @JsonProperty(required = true)
    @JsonPropertyDescription("总分(满分70)")
    public int totalScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("爆款概率,0-100,基于总分加权计算(totalScore*100/70)")
    public int viralProbability;

    @JsonProperty(required = true)
    @JsonPropertyDescription("合规审查结果摘要(由 MCP server 给出)")
    public String complianceVerdict;

    @JsonProperty(required = true)
    @JsonPropertyDescription("命中的违禁词列表,如无则为空数组")
    public List<String> hitBannedWords;

    @JsonProperty(required = true)
    @JsonPropertyDescription("改写后的优化标题(更吸引人、合规、契合博主调性)")
    public String rewrittenTitle;

    @JsonProperty(required = true)
    @JsonPropertyDescription("改写后的优化正文")
    public String rewrittenBody;

    @JsonProperty(required = true)
    @JsonPropertyDescription("推荐 hashtag(3-6 个,优先采用博主常用 tag 模板)")
    public List<String> recommendedTags;

    @JsonProperty(required = true)
    @JsonPropertyDescription("用于改写的相似爆款笔记 id 列表")
    public List<String> referencedViralIds;
}
