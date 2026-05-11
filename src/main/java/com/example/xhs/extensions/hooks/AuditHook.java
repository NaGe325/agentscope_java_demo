package com.example.xhs.extensions.hooks;

import io.agentscope.core.hook.Hook;
import io.agentscope.core.hook.HookEvent;
import io.agentscope.core.hook.PostActingEvent;
import io.agentscope.core.hook.PostCallEvent;
import io.agentscope.core.hook.PostReasoningEvent;
import io.agentscope.core.hook.PreActingEvent;
import io.agentscope.core.hook.PreCallEvent;
import io.agentscope.core.message.ToolUseBlock;
import reactor.core.publisher.Mono;

/**
 * Lightweight per-agent tracer printed to stdout for the demo.
 *
 * <p>In production you would replace the println calls with OpenTelemetry spans —
 * the {@link Hook} contract is the same; this hook just chooses the cheapest sink.
 */
public class AuditHook implements Hook {

    private final String label;

    public AuditHook(String label) {
        this.label = label;
    }

    @Override
    public <T extends HookEvent> Mono<T> onEvent(T event) {
        if (event instanceof PreCallEvent) {
            System.out.println("\n┌─ [" + label + "] 开始");
        } else if (event instanceof PreActingEvent e) {
            ToolUseBlock tu = e.getToolUse();
            String args = String.valueOf(tu.getInput());
            if (args.length() > 120) args = args.substring(0, 117) + "...";
            System.out.println("│  🛠  调用: " + tu.getName() + "  args=" + args);
        } else if (event instanceof PostActingEvent e) {
            ToolUseBlock tu = e.getToolUse();
            System.out.println("│  ✅ 完成: " + tu.getName());
        } else if (event instanceof PostReasoningEvent) {
            System.out.println("│  💭 推理完成");
        } else if (event instanceof PostCallEvent) {
            System.out.println("└─ [" + label + "] 结束");
        }
        return Mono.just(event);
    }

    @Override
    public int priority() {
        return 50;
    }
}
