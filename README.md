# AgentScope Java Demo · 小红书爆款潜力评分 (Xhs Viral Scorer)

基于 [AgentScope Java](https://github.com/agentscope-ai/agentscope-java) 1.0.12 构建的**多 Agent 文案评估流水线**。输入一段小红书文案,7 个专精 Agent 接力完成:**召回相似爆款 → 6 维度打分 → 合规审查 → 优化改写 → 沉淀用户偏好 → 生成最终报告**。

> 这个 demo 的目的是把 AgentScope 的**所有核心能力**(ReAct / PlanNotebook / Structured Output / RAG / Long-term Memory / MCP / Hook 系统)在一个真实场景里串起来。

---

## 🎯 场景

```
[输入: 一篇小红书文案]
  ↓
🗂  Planner    ── 用 PlanNotebook 拆出 5 步执行计划
  ↓
🔍 Retriever  ── RAG 召回 3 条最相似的爆款笔记
  ↓
📊 Scorer     ── 6 维度打分,Structured Output → ScoreCard POJO
  ↓
⚖️  Compliance ── 通过 MCP 调用违禁词检查 server,HITL 拦截高风险
  ↓
✍️  Rewriter   ── 基于评分+合规+RAG 参考,产出优化版本
  ↓
🧠 Memorizer  ── 把用户画像沉淀到 Long-term Memory(文件持久化)
  ↓
📋 Reporter   ── 聚合一切,Structured Output → ScoreReport POJO
  ↓
[输出: 评分 / 命中违禁词 / 改写版本 / 推荐 hashtag]
```

---

## 🧩 演示了哪些 AgentScope 核心能力

| 能力 | 在哪里用到 | 关键代码 |
|------|-----------|--------|
| **ReAct 范式** | 7 个 Agent 全部基于 `ReActAgent` | [`AgentFactory`](src/main/java/com/example/xhs/agents/AgentFactory.java) |
| **PlanNotebook** | Planner 自动拆任务,生成可追踪的 5 步计划 | `.planNotebook(planNotebook).enablePlan()` |
| **Structured Output** | Scorer / Reporter 通过 `call(Msg, Class)` 强类型化输出 | [`ScoreCard`](src/main/java/com/example/xhs/model/ScoreCard.java) / [`ScoreReport`](src/main/java/com/example/xhs/model/ScoreReport.java) |
| **RAG** | Retriever 用 `SimpleKnowledge` + DashScope `text-embedding-v3` 检索 20 条爆款 mock | [`ViralNotesKnowledgeBase`](src/main/java/com/example/xhs/rag/ViralNotesKnowledgeBase.java) |
| **Long-term Memory** | Memorizer 持久化用户画像到 `~/.xhs-scorer/user-default.json`,跨 session 累积 | [`FileBasedLongTermMemory`](src/main/java/com/example/xhs/memory/FileBasedLongTermMemory.java) |
| **MCP 协议** | 子进程 stdio MCP server 暴露 `check_banned_words` 工具,主进程通过 `McpClientBuilder` 接入 | [`ComplianceMcpServer`](src/main/java/com/example/xhs/mcp/ComplianceMcpServer.java) + [`ComplianceMcpClient`](src/main/java/com/example/xhs/mcp/ComplianceMcpClient.java) |
| **Hook 系统(审计)** | 所有 Agent 挂 `AuditHook`,打印 ReAct 五类生命周期事件 | [`AuditHook`](src/main/java/com/example/xhs/hooks/AuditHook.java) |
| **Hook 系统(HITL)** | Compliance Agent 挂 `HumanInTheLoopHook`,高风险时 `event.stopAgent()` | [`HumanInTheLoopHook`](src/main/java/com/example/xhs/hooks/HumanInTheLoopHook.java) |
| **响应式架构** | 全链路 `Mono<Msg>`,可异步组合 | [`XhsScorerApplication`](src/main/java/com/example/xhs/XhsScorerApplication.java) |

---

## 🚀 快速开始

### 1. 准备 API Key

到 [DashScope 控制台](https://dashscope.console.aliyun.com/) 申请 API Key(qwen-plus + text-embedding-v3 都有新人免费额度)。

```bash
export DASHSCOPE_API_KEY=sk-xxxxxxxxxxxxxxxx
```

### 2. 运行

需要 **JDK 17+** 与 **Maven 3.8+**。

```bash
mvn clean package -DskipTests
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar --sample
```

> ⚠️ 因为 MCP server 是作为子进程启动的,**必须先打 fat jar 再用 `java -jar` 跑**——`mvn exec:java` 模式下 `java.class.path` 不完整,子进程会找不到 main class。

### 3. 输入自定义文案

```bash
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar \
  "标题：xxx" \
  "正文：xxx" \
  "标签：#a #b #c" \
  --auto
```

`--auto` 表示 HITL 自动放行(否则高风险违禁词会停下来交互式询问)。

### 4. 预期输出(节选)

```
📚 RAG 知识库就绪: 已索引 20 篇爆款笔记
🔌 MCP server 已就绪: xhs-compliance (子进程)
⚙  基础设施就绪 (13707ms)

┌─ [Planner] 开始
│  🛠  调用: create_plan  args={name=小红书文案评估与优化流程, ...}
└─ [Planner] 结束

┌─ [Retriever] 开始
│  🛠  调用: retrieve_knowledge  args={limit=3, query=...}
└─ [Retriever] 结束

... (Scorer / Compliance / Rewriter / Memorizer / Reporter)

  ⚠️  HITL: 检测到高风险违禁词命中
  └─ 工具返回: {"hit_count":9, "risk_level":"high", ...}

📊 最终评估报告
══════════════════════════════════════════════════════════════════════
分数明细 (满分60):  标题4  人设2  痛点5  视觉3  钩子1  合规0
总分: 15 / 60   爆款概率: 25%
合规结论: 拒绝发布:含高风险违禁词,需立即整改
命中违禁词: 最强、第一、根治、100%有效、神级、天花板、vx、加我、私聊

── 改写后标题 ──
30岁油皮熬夜党实录｜28天淡斑+稳痘印，素颜被同事追着问链接✨

── 改写后正文 ──
(改写后的优化正文,300-500 字)

推荐 hashtag: #30岁护肤实录 #油皮淡斑精华 ...
RAG 参考爆款: v01, v02, v20
⏱  Pipeline 总耗时: 83736ms
```

---

## 📁 项目结构

```
agentscope_java_demo/
├── pom.xml
├── README.md
└── src/main/
    ├── java/com/example/xhs/
    │   ├── XhsScorerApplication.java       # main 入口 + 7 阶段编排
    │   ├── agents/
    │   │   └── AgentFactory.java           # 7 个 Agent 工厂
    │   ├── model/
    │   │   ├── XhsPost.java                 # 输入文案
    │   │   ├── ScoreCard.java               # Structured Output: 6 维度评分
    │   │   ├── ScoreReport.java             # Structured Output: 最终报告
    │   │   └── UserPreference.java          # 长期记忆数据结构
    │   ├── rag/
    │   │   └── ViralNotesKnowledgeBase.java # 20 条爆款笔记知识库
    │   ├── memory/
    │   │   └── FileBasedLongTermMemory.java # 文件持久化 Long-term Memory
    │   ├── mcp/
    │   │   ├── ComplianceMcpServer.java     # 子进程: stdio MCP server
    │   │   └── ComplianceMcpClient.java     # 主进程: MCP 客户端封装
    │   └── hooks/
    │       ├── AuditHook.java               # 全链路审计日志
    │       └── HumanInTheLoopHook.java      # 高风险违禁词时 HITL 拦截
    └── resources/
        ├── viral_notes.json                 # 20 条 mock 爆款笔记(供 RAG 索引)
        ├── banned_words.json                # 5 类违禁词库(供 MCP server 使用)
        ├── sample_input.txt                 # 内置测试文案(故意含 9 个违禁词)
        └── simplelogger.properties          # 日志降噪配置
```

---

## 🏗  架构关键决策

### 为什么手动编排,而不用 SequentialPipeline?

`SequentialPipeline` 的契约是 `Mono<Msg>` → `Mono<Msg>`,但 Scorer 和 Reporter 需要用 `agent.call(Msg, Class)` 强类型化输出 `ScoreCard` / `ScoreReport` POJO,这两个签名不兼容。所以 [`XhsScorerApplication`](src/main/java/com/example/xhs/XhsScorerApplication.java) 显式 `block()` 每一阶段,把 JSON 串行串起来。

### 为什么 MCP server 是 Java 子进程,而不是 Python/Node?

`mcp-core` Java SDK 自带了完整的 server 端实现(`McpServer.sync()` + `StdioServerTransportProvider`),无外部语言依赖,跨平台一致。客户端通过 `McpClientBuilder.stdioTransport("java", "-cp", classpath, ServerMain)` 启动子进程,继承父进程的 classpath,**所以必须打 fat jar 跑**。

### 为什么 Long-term Memory 自己实现了一份?

AgentScope 1.0.12 内置的 `LongTermMemory` 实现都依赖外部服务(阿里云百炼 / Mem0 / ReMe),demo 想要零外部依赖。`LongTermMemory` 只是一个 `record` + `retrieve` 双方法接口,自己用 Jackson 写文件最简单。

### 关于依赖版本:MCP 锁在 0.17.0

`pom.xml` 里 `mcp.version=0.17.0`,因为 AgentScope 1.0.12 调用了 `McpJsonMapper.getDefault()`——这个方法在 0.18.x 被删除了。强行升 0.18 会 NoSuchMethodError。

---

## 🔧 常见自定义

- **换模型**:在 [`AgentFactory.buildModel()`](src/main/java/com/example/xhs/agents/AgentFactory.java) 改成 `OpenAIChatModel` / `AnthropicChatModel` / `OllamaChatModel`,**记得同时换 formatter** (`OpenAIChatFormatter` / `AnthropicChatFormatter` / `OllamaChatFormatter`)
- **加新评分维度**:在 [`ScoreCard`](src/main/java/com/example/xhs/model/ScoreCard.java) 加字段 + `@JsonPropertyDescription`,Structured Output 自动适配
- **接真知识库**:把 `ViralNotesKnowledgeBase` 的 InMemoryStore 换成 `MilvusStore` / `QdrantStore` / `PgVectorStore` / `ElasticsearchStore`(都是 AgentScope 自带的)
- **加更多 MCP 工具**:在 `ComplianceMcpServer` 里再 `tools(...)` 注册一个 `SyncToolSpecification`
- **接真长期记忆**:把 `FileBasedLongTermMemory` 换成 `BailianLongTermMemory` 或 `Mem0LongTermMemory`(都需要相应 API key)
- **加并行扇出**:用 `FanoutPipeline` 让多个 Scorer 并行打分后投票

---

## 🧪 验证 Long-term Memory 在工作

跑两次 `--sample`,然后:

```bash
cat ~/.xhs-scorer/user-default.json
```

应该能看到 `submissionCount` 累加,`historyHighlights` 追加最近的提交摘要——证明跨 JVM 运行的记忆持久化是真的。

---

## 📚 延伸阅读

- AgentScope Java 文档: https://java.agentscope.io/
- AgentScope Java 源码: https://github.com/agentscope-ai/agentscope-java
- MCP 协议: https://modelcontextprotocol.io/

---

## License

Apache License 2.0
