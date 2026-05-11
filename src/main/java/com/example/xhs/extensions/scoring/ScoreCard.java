package com.example.xhs.extensions.scoring;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * Structured-output target for the Scorer agent.
 *
 * <p>AgentScope's {@code StructuredOutputCapableAgent} reads JSON-Schema-style hints
 * from {@link JsonPropertyDescription} annotations to coerce the LLM into producing
 * a JSON object matching this shape.
 *
 * <p><b>7 dimensions, 0-10 each, total 70.</b> The new {@code personaFitScore} measures
 * fit with the loaded {@code CreatorProfile} (positioning, audience, winning patterns).
 */
public class ScoreCard {

    @JsonProperty(required = true)
    @JsonPropertyDescription("标题吸引力评分,0-10。看是否含数字、悬念、对比、痛点。")
    public int titleScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("人设真实感评分,0-10。第一人称视角、真实细节、生活痕迹。")
    public int personaScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("痛点共鸣评分,0-10。是否击中目标人群的真实痛点或欲望。")
    public int painPointScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("视觉/排版评分,0-10。emoji、分段、画面感、可读性。")
    public int visualScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("互动钩子评分,0-10。结尾是否引导评论/收藏/关注。")
    public int hookScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("合规性评分,0-10。无违禁词、无虚假宣传则得满分。")
    public int complianceScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("博主调性契合度评分,0-10。基于 CreatorProfile:是否命中博主的内容支柱、"
            + "核心受众痛点、过往爆款套路;是否违反'必须避免'清单。")
    public int personaFitScore;

    @JsonProperty(required = true)
    @JsonPropertyDescription("3-5 条具体可执行的改进建议(中文)")
    public List<String> suggestions;

    @JsonProperty(required = true)
    @JsonPropertyDescription("综合评语,2-3 句话总结这篇文案的最大优点和短板")
    public String overallComment;

    public int totalScore() {
        return titleScore + personaScore + painPointScore + visualScore + hookScore
                + complianceScore + personaFitScore;
    }

    public int viralProbability() {
        return Math.min(100, totalScore() * 100 / 70);
    }
}
