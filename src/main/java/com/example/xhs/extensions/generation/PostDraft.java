package com.example.xhs.extensions.generation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.example.xhs.core.XhsPost;
import java.util.List;

/**
 * Structured-output target for the {@code Generator} agent: a draft post
 * generated <em>for the loaded creator</em> on a given topic.
 *
 * <p>Stays a separate POJO from {@link XhsPost} because the agent also produces
 * meta-information (which subgroup the post targets, which winning pattern it
 * leverages, opening hook, etc.) that the downstream scoring pipeline never
 * needs to see in its compact form.
 */
public class PostDraft {

    @JsonProperty(required = true)
    @JsonPropertyDescription("生成的小红书标题。必须遵循博主标题公式至少一条,带 1-2 个 emoji,80 字内。")
    public String title;

    @JsonProperty(required = true)
    @JsonPropertyDescription("生成的小红书正文,3-4 段,300-500 字。第一人称,包含具体场景细节,结尾含互动钩子。")
    public String body;

    @JsonProperty(required = true)
    @JsonPropertyDescription("3-6 个 hashtag(不含 # 号),优先采用博主常用 tag 模板。")
    public List<String> tags;

    @JsonProperty(required = true)
    @JsonPropertyDescription("本篇主要瞄准博主的哪个子受众群体(填群体名,如 '在校求职党' / '留学生回国群体' / '应届/已工作 1-3 年跳槽党')。")
    public String targetSubgroup;

    @JsonProperty(required = true)
    @JsonPropertyDescription("本篇主要采用了哪一条博主标题公式或钩子手法(简短一句话引述)。")
    public String winningPatternUsed;

    @JsonProperty(required = true)
    @JsonPropertyDescription("开头钩子的一句话理由(为什么这样开头能抓住目标受众)。")
    public String openingHookReason;

    @JsonProperty(required = true)
    @JsonPropertyDescription("结尾的互动钩子原句(评论扣 X / 收藏 / 转发 / 关注 等)。")
    public String closingCta;

    /** Convert to the canonical {@link XhsPost} for piping into the scoring stages. */
    public XhsPost toXhsPost() {
        return new XhsPost(title, body, tags);
    }
}
