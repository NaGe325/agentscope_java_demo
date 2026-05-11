package com.example.xhs.extensions.profile;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * Account-level positioning + audience analytics for a single creator.
 *
 * <p>Loaded once from {@code resources/creator/creator_profile.json} via
 * {@link CreatorProfileLoader}. Used to:
 * <ul>
 *   <li>Inject context into every Scorer/Rewriter/Generator system prompt — so
 *       agents grade and rewrite copy <em>for this specific creator</em>, not in the
 *       abstract.</li>
 *   <li>Back the {@link CreatorProfileTool} so agents can fetch any slice
 *       (positioning / audience / winning patterns) as a ReAct tool call.</li>
 * </ul>
 *
 * <p>Extra/unknown JSON fields are tolerated to keep the file forward-compatible.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class CreatorProfile {

    @JsonProperty("creator_id")
    public String creatorId;

    @JsonProperty("display_name")
    public String displayName;

    public String platform;

    @JsonProperty("account_positioning")
    public Positioning positioning;

    @JsonProperty("audience_demographics")
    public Audience audience;

    @JsonProperty("winning_patterns")
    public WinningPatterns winningPatterns;

    @JsonProperty("publishing_strategy")
    public PublishingStrategy publishingStrategy;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Positioning {
        @JsonProperty("one_line_pitch")
        public String oneLinePitch;
        @JsonProperty("core_identity")
        public List<String> coreIdentity;
        @JsonProperty("content_pillars_ranked")
        public List<Pillar> contentPillars;
        @JsonProperty("tone_traits")
        public List<String> toneTraits;
        public String differentiator;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Pillar {
        public String name;
        public Double weight;
        public List<String> examples;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Audience {
        @JsonProperty("stat_period")
        public String statPeriod;
        public Map<String, Double> gender;
        @JsonProperty("age_distribution")
        public Map<String, Double> ageDistribution;
        @JsonProperty("top_cities")
        public List<String> topCities;
        @JsonProperty("core_audience_persona")
        public String corePersona;
        public List<Subgroup> subgroups;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Subgroup {
        public String name;
        public Double share;
        public List<String> needs;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WinningPatterns {
        @JsonProperty("title_formulas")
        public List<String> titleFormulas;
        @JsonProperty("hook_devices")
        public List<String> hookDevices;
        @JsonProperty("must_have_elements")
        public List<String> mustHave;
        @JsonProperty("avoid_elements")
        public List<String> avoid;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PublishingStrategy {
        public String ratio;
        @JsonProperty("best_posting_window")
        public String bestPostingWindow;
        @JsonProperty("tag_template")
        public List<String> tagTemplate;
    }

    /** Compact, prompt-ready single-block briefing. Used as a system-prompt suffix. */
    public String toPromptBlock() {
        StringBuilder sb = new StringBuilder();
        sb.append("【博主定位】\n");
        if (positioning != null) {
            if (positioning.oneLinePitch != null) sb.append("- 一句话: ").append(positioning.oneLinePitch).append('\n');
            if (positioning.coreIdentity != null) sb.append("- 核心身份: ").append(String.join("、", positioning.coreIdentity)).append('\n');
            if (positioning.contentPillars != null) {
                sb.append("- 内容支柱(按权重):\n");
                for (Pillar p : positioning.contentPillars) {
                    sb.append("  · ").append(p.name);
                    if (p.weight != null) sb.append(" (权重 ").append(String.format("%.0f%%", p.weight * 100)).append(")");
                    sb.append('\n');
                }
            }
            if (positioning.toneTraits != null) sb.append("- 调性: ").append(String.join("、", positioning.toneTraits)).append('\n');
        }
        sb.append("\n【粉丝画像】\n");
        if (audience != null) {
            if (audience.corePersona != null) sb.append("- 核心受众: ").append(audience.corePersona).append('\n');
            if (audience.ageDistribution != null) sb.append("- 主力年龄段: 18-24=").append(pct(audience.ageDistribution.get("18-24")))
                    .append(", 25-34=").append(pct(audience.ageDistribution.get("25-34"))).append('\n');
            if (audience.topCities != null && !audience.topCities.isEmpty())
                sb.append("- 主要城市: ").append(String.join("、", audience.topCities)).append('\n');
            if (audience.subgroups != null) {
                sb.append("- 子受众群体:\n");
                for (Subgroup g : audience.subgroups) {
                    sb.append("  · ").append(g.name);
                    if (g.share != null) sb.append(" (").append(pct(g.share)).append(")");
                    if (g.needs != null && !g.needs.isEmpty()) sb.append(" 关心: ").append(String.join("/", g.needs));
                    sb.append('\n');
                }
            }
        }
        sb.append("\n【爆款套路】\n");
        if (winningPatterns != null) {
            if (winningPatterns.titleFormulas != null) {
                sb.append("- 标题公式:\n");
                for (String f : winningPatterns.titleFormulas) sb.append("  · ").append(f).append('\n');
            }
            if (winningPatterns.mustHave != null) sb.append("- 必须包含: ").append(String.join("、", winningPatterns.mustHave)).append('\n');
            if (winningPatterns.avoid != null) sb.append("- 必须避免: ").append(String.join("、", winningPatterns.avoid)).append('\n');
        }
        return sb.toString();
    }

    private static String pct(Double d) {
        if (d == null) return "?";
        return String.format("%.0f%%", d * 100);
    }
}
