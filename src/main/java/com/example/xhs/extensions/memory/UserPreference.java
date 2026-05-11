package com.example.xhs.extensions.memory;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;

/**
 * Persisted long-term knowledge about a single user/creator, built up across sessions.
 *
 * <p>Stored as JSON by {@link FileBasedLongTermMemory}. Conceptually different from
 * {@code CreatorProfile}: that one is the <em>static</em>, editorially-curated identity;
 * this one is <em>derived</em> from runtime submissions.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserPreference {
    public String userId;
    public List<String> preferredCategories = new ArrayList<>();
    public List<String> commonStyleTraits = new ArrayList<>();
    public List<String> recurringPitfalls = new ArrayList<>();
    public List<String> historyHighlights = new ArrayList<>();
    public int submissionCount;

    public UserPreference() {}

    public UserPreference(String userId) {
        this.userId = userId;
    }

    public String summarize() {
        StringBuilder sb = new StringBuilder();
        sb.append("[历史画像 user=").append(userId).append(", 提交次数=").append(submissionCount).append("]\n");
        if (!preferredCategories.isEmpty())
            sb.append("- 常见品类: ").append(String.join("、", preferredCategories)).append('\n');
        if (!commonStyleTraits.isEmpty())
            sb.append("- 风格特征: ").append(String.join("、", commonStyleTraits)).append('\n');
        if (!recurringPitfalls.isEmpty())
            sb.append("- 反复出现的问题: ").append(String.join("、", recurringPitfalls)).append('\n');
        if (!historyHighlights.isEmpty()) {
            sb.append("- 近期记录:\n");
            for (String h : historyHighlights) sb.append("  · ").append(h).append('\n');
        }
        return sb.toString();
    }
}
