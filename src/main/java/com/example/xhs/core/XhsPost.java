package com.example.xhs.core;

import java.util.List;

/**
 * Raw user-submitted Xiaohongshu (Little Red Book) post awaiting evaluation.
 *
 * <p>Lives in {@code core} because both the {@code scoring} extension (which consumes posts)
 * and the {@code generation} extension (which produces them) depend on the same shape.
 */
public record XhsPost(String title, String body, List<String> tags) {

    public String prettyPrint() {
        StringBuilder sb = new StringBuilder();
        sb.append("【标题】").append(title).append('\n');
        sb.append("【正文】").append(body).append('\n');
        if (tags != null && !tags.isEmpty()) {
            sb.append("【标签】");
            for (int i = 0; i < tags.size(); i++) {
                if (i > 0) sb.append(' ');
                sb.append('#').append(tags.get(i));
            }
        }
        return sb.toString();
    }
}
