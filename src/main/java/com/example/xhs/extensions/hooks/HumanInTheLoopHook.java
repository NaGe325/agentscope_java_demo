package com.example.xhs.extensions.hooks;

import io.agentscope.core.hook.Hook;
import io.agentscope.core.hook.HookEvent;
import io.agentscope.core.hook.PostActingEvent;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import java.util.Scanner;
import reactor.core.publisher.Mono;

/**
 * After the {@code check_banned_words} MCP tool runs, if the result includes
 * {@code "risk_level":"high"}, this hook pauses the pipeline and asks the operator
 * to confirm continuing.
 *
 * <p>This is the canonical Human-in-the-Loop pattern in AgentScope: a hook on a
 * {@link PostActingEvent} inspects the tool's output, then either lets execution
 * proceed or calls {@link PostActingEvent#stopAgent()} to halt this agent's ReAct
 * loop. State (memory, plan, retrieved docs) is preserved either way.
 */
public class HumanInTheLoopHook implements Hook {

    private final boolean autoApprove;

    public HumanInTheLoopHook(boolean autoApprove) {
        this.autoApprove = autoApprove;
    }

    @Override
    public <T extends HookEvent> Mono<T> onEvent(T event) {
        if (!(event instanceof PostActingEvent post)) return Mono.just(event);
        if (!"check_banned_words".equals(post.getToolUse().getName())) return Mono.just(event);

        String output = extractText(post.getToolResult());
        if (!output.contains("\"risk_level\":\"high\"")) return Mono.just(event);

        System.out.println("\n  ⚠️  HITL: 检测到高风险违禁词命中");
        System.out.println("  └─ 工具返回: " + (output.length() > 200 ? output.substring(0, 200) + "..." : output));

        if (autoApprove) {
            System.out.println("  └─ [autoApprove=true] 自动放行,继续流水线");
            return Mono.just(event);
        }

        System.out.print("  └─ 是否继续生成改写版本? [y/N]: ");
        try (Scanner sc = new Scanner(System.in)) {
            String line = sc.nextLine();
            if (line == null || !line.trim().equalsIgnoreCase("y")) {
                System.out.println("  └─ 用户拒绝,提前终止 Compliance agent");
                post.stopAgent();
            }
        } catch (Exception ignore) {
            // stdin may be closed in some environments — default to continuing.
        }
        return Mono.just(event);
    }

    @Override
    public int priority() {
        return 60; // run after the AuditHook so the warning appears below the tool log
    }

    private static String extractText(ToolResultBlock result) {
        if (result == null || result.getOutput() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (ContentBlock b : result.getOutput()) {
            if (b instanceof TextBlock t) sb.append(t.getText());
        }
        return sb.toString();
    }
}
