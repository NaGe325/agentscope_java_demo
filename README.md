# AgentScope Java Demo - AI 编辑部 (Multi-Agent Pipeline)

基于 [AgentScope Java](https://github.com/agentscope-ai/agentscope-java) 1.0.12 构建的**多 Agent 协作示例**:四个专精 Agent 接力完成一篇文章的创作。

## 🎯 场景

输入一个主题(如 `ai-agent` / `rag` / `mcp`),流水线自动:

```
[主题]
  ↓
🔍 Researcher  ── 调用 search_knowledge_base 工具收集要点
  ↓
✍️  Writer      ── 基于要点撰写 300-500 字草稿
  ↓
🧐 Reviewer    ── 对草稿打分并提改进建议
  ↓
📝 Editor      ── 整合反馈,产出终稿
  ↓
[终稿]
```

## 🧩 演示了哪些 AgentScope 核心能力?

| 能力 | 在哪里用到 |
|------|-----------|
| **ReActAgent** | 4 个 Agent 都是 ReAct 范式,自动循环"思考→行动→观察" |
| **Toolkit + @Tool 注解** | `ResearchTools` 用注解暴露 mock 知识库工具,自动生成 schema |
| **SequentialPipeline** | 把 4 个 Agent 串成流水线,前一个的输出 = 下一个的输入 |
| **Hook 系统** | `PipelineLoggingHook` 监听每个 Agent 的生命周期事件 |
| **响应式流(Reactor)** | 整个 pipeline 是 `Mono<Msg>`,可异步组合 |

## 🚀 快速开始

### 1. 准备 API Key

到 [DashScope 控制台](https://dashscope.console.aliyun.com/) 申请 API Key(qwen-plus 新人有免费额度)。

```bash
export DASHSCOPE_API_KEY=sk-xxxxxxxxxxxxxxxx
```

### 2. 运行

需要 **JDK 17+** 与 **Maven 3.8+**。

```bash
# 方式一: 用 mvn exec(无需打包)
mvn -q compile exec:java -Dexec.args="ai-agent"

# 方式二: 不传参数,运行时输入
mvn -q compile exec:java

# 方式三: 打包成可执行 jar
mvn -q clean package
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar rag
```

### 3. 预期输出(节选)

```
╔══════════════════════════════════════════════════════════════════╗
║   AgentScope Java Demo - AI 编辑部                                ║
╚══════════════════════════════════════════════════════════════════╝

>>> 主题: ai-agent

┌─ [Researcher] 开始处理
│   🛠  调用工具: search_knowledge_base  args={topic=ai-agent}
│   ✅ 工具完成: search_knowledge_base
│   💭 推理完成
└─ [Researcher] 处理结束

┌─ [Writer] 开始处理
│   💭 推理完成
└─ [Writer] 处理结束

... (Reviewer / Editor)

📰 终稿
======================================================================
(自动生成的文章正文)
【主编批注】本次重点改进了开头的吸引力 ...
======================================================================
⏱  总耗时: 23147ms
```

## 📁 项目结构

```
agentscope_java_demo/
├── pom.xml
├── README.md
└── src/main/java/com/example/agentscope/demo/
    ├── EditorialTeamApplication.java     # main 入口 + Pipeline 编排
    ├── agents/
    │   └── AgentFactory.java             # 4 个 Agent 的工厂方法
    ├── tools/
    │   └── ResearchTools.java            # @Tool 注解的 mock 知识库
    └── hooks/
        └── PipelineLoggingHook.java      # 跟踪每个 Agent 生命周期的 Hook
```

## 🔧 常见自定义

- **换模型**:在 `AgentFactory.buildModel()` 改成 `OpenAIChatModel` / `AnthropicChatModel` / `OllamaChatModel`,注意同时换 formatter
- **加 Agent**:在 `EditorialTeamApplication` 的 pipeline builder 里 `addAgent()`
- **接真知识库**:把 `ResearchTools` 改成调向量库 / Web 搜索 API
- **并行扇出**:把 `SequentialPipeline` 换成 `FanoutPipeline`,让多个审稿人同时打分

## 📚 延伸阅读

- AgentScope Java 文档: https://java.agentscope.io/
- 框架源码: https://github.com/agentscope-ai/agentscope-java

## License

Apache License 2.0
