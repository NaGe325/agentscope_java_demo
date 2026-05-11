package com.example.xhs.extensions.profile;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

/**
 * Exposes the {@link CreatorProfile} as three ReAct-callable tools so agents can
 * <em>lazily</em> fetch any slice of the creator's positioning during reasoning,
 * rather than always paying for the full block in every system prompt.
 *
 * <p>Register with: {@code toolkit.registerTool(new CreatorProfileTool(profile));}.
 */
public class CreatorProfileTool {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final CreatorProfile profile;

    public CreatorProfileTool(CreatorProfile profile) {
        this.profile = profile;
    }

    @Tool(
            name = "get_creator_positioning",
            description = "获取当前博主的账号定位:一句话定位、核心身份标签、内容支柱(按权重)、调性、差异化。"
                    + "在生成新文案或判断'人设契合度'时务必先调用一次。"
    )
    public String getCreatorPositioning() {
        try {
            return JSON.writeValueAsString(profile.positioning);
        } catch (Exception e) {
            return "{\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    @Tool(
            name = "get_audience_profile",
            description = "获取当前博主的粉丝画像:性别/年龄分布、TOP 城市、核心受众一句话描述、子受众群体及其需求。"
                    + "在打 painPointScore(痛点共鸣)、构造钩子、选择话题切入角度时调用。"
    )
    public String getAudienceProfile() {
        try {
            return JSON.writeValueAsString(profile.audience);
        } catch (Exception e) {
            return "{\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    @Tool(
            name = "get_creator_winning_patterns",
            description = "获取当前博主过往爆款的套路库:标题公式、钩子手法、必须包含/必须避免的元素。"
                    + "在生成新标题、改写文案、扣分项判断(违背套路)时调用。"
    )
    public String getCreatorWinningPatterns() {
        try {
            return JSON.writeValueAsString(profile.winningPatterns);
        } catch (Exception e) {
            return "{\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    @Tool(
            name = "get_publishing_strategy",
            description = "获取当前博主的发布策略:干货/情绪配比、最佳发布时段、推荐 hashtag 模板。"
                    + "在 Reporter 给出最终建议、Rewriter 选 tag 时调用。"
    )
    public String getPublishingStrategy(
            @ToolParam(name = "_unused", required = false, description = "无需传参") String _unused) {
        try {
            return JSON.writeValueAsString(profile.publishingStrategy);
        } catch (Exception e) {
            return "{\"error\":\"" + e.getMessage() + "\"}";
        }
    }
}
