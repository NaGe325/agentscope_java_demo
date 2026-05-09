package com.example.agentscope.demo;

import com.example.agentscope.demo.agents.AgentFactory;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.pipeline.SequentialPipeline;
import java.time.Duration;
import java.util.Scanner;

/**
 * Entry point for the AgentScope Java multi-agent demo.
 *
 * <p>Pipeline: Researcher → Writer → Reviewer → Editor
 *
 * <p>The output of each agent feeds the next via {@link SequentialPipeline}.
 * Run with:
 * <pre>
 *   export DASHSCOPE_API_KEY=sk-xxx
 *   mvn compile exec:java
 * </pre>
 */
public class EditorialTeamApplication {

    public static void main(String[] args) {
        printBanner();

        String apiKey = resolveApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("✗ 未找到 DashScope API Key。请设置环境变量 DASHSCOPE_API_KEY 后重试。");
            System.exit(1);
        }

        // Read topic from CLI arg or stdin
        String topic = (args.length > 0)
                ? String.join(" ", args)
                : promptForTopic();

        System.out.println("\n>>> 主题: " + topic + "\n");

        // 1) Build the four specialized agents
        ReActAgent researcher = AgentFactory.createResearcher(apiKey);
        ReActAgent writer     = AgentFactory.createWriter(apiKey);
        ReActAgent reviewer   = AgentFactory.createReviewer(apiKey);
        ReActAgent editor     = AgentFactory.createEditor(apiKey);

        // 2) Compose them into a sequential pipeline
        SequentialPipeline pipeline = SequentialPipeline.builder()
                .addAgent(researcher)
                .addAgent(writer)
                .addAgent(reviewer)
                .addAgent(editor)
                .build();

        // 3) Initial input
        Msg input = Msg.builder()
                .name("user")
                .role(MsgRole.USER)
                .content(TextBlock.builder().text("请围绕主题撰写一篇文章: " + topic).build())
                .build();

        // 4) Execute
        long start = System.currentTimeMillis();
        Msg result = pipeline.execute(input).block(Duration.ofMinutes(5));
        long elapsed = System.currentTimeMillis() - start;

        // 5) Print the final article
        System.out.println("\n" + "=".repeat(70));
        System.out.println("📰 终稿");
        System.out.println("=".repeat(70));
        if (result != null) {
            System.out.println(result.getTextContent());
        } else {
            System.out.println("[流水线没有产出结果]");
        }
        System.out.println("=".repeat(70));
        System.out.println("⏱  总耗时: " + elapsed + "ms\n");
    }

    private static String resolveApiKey() {
        String key = System.getenv("DASHSCOPE_API_KEY");
        if (key == null || key.isBlank()) {
            key = System.getProperty("dashscope.api-key");
        }
        return key;
    }

    private static String promptForTopic() {
        System.out.print("请输入文章主题(可选关键词: ai-agent / rag / mcp): ");
        try (Scanner sc = new Scanner(System.in)) {
            String line = sc.nextLine();
            return (line == null || line.isBlank()) ? "ai-agent" : line.trim();
        }
    }

    private static void printBanner() {
        System.out.println("""

                ╔══════════════════════════════════════════════════════════════════╗
                ║   AgentScope Java Demo - AI 编辑部 (Multi-Agent Pipeline)        ║
                ║                                                                  ║
                ║   Researcher → Writer → Reviewer → Editor                        ║
                ╚══════════════════════════════════════════════════════════════════╝
                """);
    }
}
