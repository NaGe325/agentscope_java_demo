package com.example.agentscope.demo.hooks;

import io.agentscope.core.hook.Hook;
import io.agentscope.core.hook.HookEvent;
import io.agentscope.core.hook.PostActingEvent;
import io.agentscope.core.hook.PostReasoningEvent;
import io.agentscope.core.hook.PreActingEvent;
import io.agentscope.core.hook.PreCallEvent;
import io.agentscope.core.hook.PostCallEvent;
import io.agentscope.core.message.ToolUseBlock;
import reactor.core.publisher.Mono;

/**
 * Lightweight hook that traces lifecycle events for one agent in the pipeline.
 *
 * <p>Demonstrates how AgentScope's unified Hook interface lets you observe (and
 * potentially modify) every phase of the ReAct loop. Here we only print -- but in
 * production this is where you'd plug in OpenTelemetry, audit logging, or HITL
 * gates via {@code event.stopAgent()}.
 */
public class PipelineLoggingHook implements Hook {

    private final String agentLabel;

    public PipelineLoggingHook(String agentLabel) {
        this.agentLabel = agentLabel;
    }

    @Override
    public <T extends HookEvent> Mono<T> onEvent(T event) {
        if (event instanceof PreCallEvent) {
            System.out.println("\n┌─ [" + agentLabel + "] 开始处理");
        } else if (event instanceof PreActingEvent e) {
            ToolUseBlock tu = e.getToolUse();
            System.out.println("│   🛠  调用工具: " + tu.getName() + "  args=" + tu.getInput());
        } else if (event instanceof PostActingEvent e) {
            ToolUseBlock tu = e.getToolUse();
            System.out.println("│   ✅ 工具完成: " + tu.getName());
        } else if (event instanceof PostReasoningEvent) {
            System.out.println("│   💭 推理完成");
        } else if (event instanceof PostCallEvent) {
            System.out.println("└─ [" + agentLabel + "] 处理结束\n");
        }
        return Mono.just(event);
    }

    @Override
    public int priority() {
        return 50; // run before most user hooks so logs come first
    }
}
