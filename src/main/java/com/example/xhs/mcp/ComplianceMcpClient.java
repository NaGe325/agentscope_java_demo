package com.example.xhs.mcp;

import io.agentscope.core.tool.mcp.McpClientBuilder;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Spawns {@link ComplianceMcpServer} as a child process and returns an AgentScope
 * {@link McpClientWrapper} bound to it.
 *
 * <p>The classpath of the parent JVM is reused for the child, so this works both in
 * {@code mvn exec:java} (classpath = mvn-managed) and {@code java -jar fatjar} (classpath = the
 * shaded jar itself).
 */
public final class ComplianceMcpClient {

    private ComplianceMcpClient() {}

    public static McpClientWrapper start() {
        String classpath = System.getProperty("java.class.path");
        String javaBin = System.getProperty("java.home") + "/bin/java";

        McpClientWrapper client = McpClientBuilder.create("xhs-compliance")
                .stdioTransport(
                        javaBin,
                        List.of("-cp", classpath, ComplianceMcpServer.class.getName()),
                        Map.of()
                )
                .timeout(Duration.ofSeconds(30))
                .initializationTimeout(Duration.ofSeconds(15))
                .buildSync();

        // Eager init so connection errors surface here, not deep inside the agent loop.
        client.initialize().block(Duration.ofSeconds(20));
        System.out.println("🔌 MCP server 已就绪: xhs-compliance (子进程)");
        return client;
    }
}
