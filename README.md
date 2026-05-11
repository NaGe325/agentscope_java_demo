# AgentScope Java Demo · 小红书博主助手 (Xhs Creator Studio)

基于 [AgentScope Java](https://github.com/agentscope-ai/agentscope-java) 1.0.12 构建的 **画像驱动 + 热点驱动的多 Agent 文案流水线**。五种工作模式:

| 模式 | 功能 | 耗时 |
|---|---|---|
| `--score` | 评分流水线(7 阶段、含人设契合度) | ~2 分钟 |
| `--generate "<话题>"` | 基于博主画像与历史笔记生成新文案 → 评分流水线 | ~2.5 分钟 |
| `--trends` | 仅拉今天热点(5 个源:HN + GitHub + Weibo + Zhihu + DEV.to),不调用 LLM | **~5 秒** |
| `--suggest` | 热点 × 博主画像 × 历史套路 → 选题建议,**交互式**选号进入生成流水线 | ~45 秒(只看建议) / ~3 分钟(进生成) |
| `--suggest --auto` | 非交互模式,自动选 #1 一条龙(等价于旧 `--suggest-and-write`) | ~3 分钟 |
| `--suggest-and-write` | 旧别名,等价于 `--suggest --auto` | ~3 分钟 |

> 这个 demo 把 AgentScope 的**所有核心能力**(ReAct · PlanNotebook · Structured Output × 4 · 双 RAG · Long-term Memory · MCP · Hook 系统 · 自定义 `@Tool` × 5)在一个真实场景里串起来,并演示如何用「**博主画像 + 实时外部热点**」把通用 LLM 流水线**收紧成「为这位博主服务、跟当下热度同步」**的专属流水线。

---

## 🎯 核心场景:`--suggest-and-write` 一条龙

```
[用户:"我不知道发什么"]
  ↓
🔥 TrendsAggregator       ── 并发拉 HackerNews + GitHub Trending,过滤 AI 关键词
  ↓
🎯 TopicSuggester (ReAct)  ── 调 get_today_trends + 画像三件套 + 历史RAG
  ↓                            ↳ Structured Output → TopicSuggestionList
                            (3-5 条选题,每条引用真实热点 URL,无编造)
  ↓ 自动选用第 1 条
🎨 Generator (ReAct)       ── 调 画像三件套 + 召回博主历史笔记
  ↓                            ↳ Structured Output → PostDraft
🗂  Planner                ── PlanNotebook 拆 5 步
🔍 Retriever              ── 从外部爆款库召回 3 条参考(AI/求职垂类)
📊 Scorer                 ── 7 维度打分(含 personaFitScore)
⚖️  Compliance (MCP)       ── 违禁词扫描 + HITL 高风险拦截
✍️  Rewriter              ── 基于评分+合规+RAG+画像,产出契合调性的改写
🧠 Memorizer              ── 沉淀本次画像到 ~/.xhs-scorer/user-default.json
📋 Reporter               ── Structured Output → ScoreReport
  ↓
[输出: 选题 + 初稿 + 评分 + 合规结论 + 改写成稿 + hashtag + 完整 JSON]
```

---

## 🧩 演示了哪些 AgentScope 核心能力

| 能力 | 在哪里用到 | 关键代码 |
|------|-----------|--------|
| **ReAct 范式** | 9 个 Agent 全部基于 `ReActAgent` | [`ScoringAgents`](src/main/java/com/example/xhs/extensions/scoring/ScoringAgents.java) / [`GenerationAgents`](src/main/java/com/example/xhs/extensions/generation/GenerationAgents.java) / [`TopicSuggesterAgents`](src/main/java/com/example/xhs/extensions/trends/TopicSuggesterAgents.java) |
| **PlanNotebook** | Planner 自动拆任务,生成可追踪的 5 步计划 | `.planNotebook(planNotebook).enablePlan()` |
| **Structured Output × 4** | Scorer→`ScoreCard` / Reporter→`ScoreReport` / Generator→`PostDraft` / Suggester→`TopicSuggestionList` | [`ScoreCard`](src/main/java/com/example/xhs/extensions/scoring/ScoreCard.java) / [`PostDraft`](src/main/java/com/example/xhs/extensions/generation/PostDraft.java) / [`TopicSuggestionList`](src/main/java/com/example/xhs/extensions/trends/TopicSuggestionList.java) |
| **RAG × 2** | 外部爆款库(`viral_notes.json`,30 条 AI/求职/留学垂类)+ 博主历史库(`creator_past_posts.json`,6 条真实),分别供 Retriever / Generator&Suggester 使用 | [`ViralNotesKnowledgeBase`](src/main/java/com/example/xhs/extensions/rag/ViralNotesKnowledgeBase.java) / [`CreatorPostsKnowledgeBase`](src/main/java/com/example/xhs/extensions/rag/CreatorPostsKnowledgeBase.java) |
| **自定义 `@Tool`** | 5 个 `@Tool` 暴露给 ReAct agent:`get_creator_positioning` / `get_audience_profile` / `get_creator_winning_patterns` / `get_publishing_strategy` / `get_today_trends` | [`CreatorProfileTool`](src/main/java/com/example/xhs/extensions/profile/CreatorProfileTool.java) / [`TrendsTool`](src/main/java/com/example/xhs/extensions/trends/TrendsTool.java) |
| **外部 HTTP 数据源** | `HackerNewsSource`(官方 Firebase API)+ `GithubTrendingSource`(HTML scrape),`TrendsAggregator` 并发+去重+超时 | [`extensions/trends/source/`](src/main/java/com/example/xhs/extensions/trends/source/) |
| **Long-term Memory** | Memorizer 持久化用户画像到 `~/.xhs-scorer/user-default.json`,跨 session 累积 | [`FileBasedLongTermMemory`](src/main/java/com/example/xhs/extensions/memory/FileBasedLongTermMemory.java) |
| **MCP 协议** | 子进程 stdio MCP server 暴露 `check_banned_words` 工具 | [`ComplianceMcpServer`](src/main/java/com/example/xhs/extensions/mcp/ComplianceMcpServer.java) + [`ComplianceMcpClient`](src/main/java/com/example/xhs/extensions/mcp/ComplianceMcpClient.java) |
| **Hook 系统(审计)** | 所有 Agent 挂 `AuditHook`,打印 ReAct 五类生命周期事件 | [`AuditHook`](src/main/java/com/example/xhs/extensions/hooks/AuditHook.java) |
| **Hook 系统(HITL)** | Compliance Agent 挂 `HumanInTheLoopHook`,高风险时 `event.stopAgent()` | [`HumanInTheLoopHook`](src/main/java/com/example/xhs/extensions/hooks/HumanInTheLoopHook.java) |

---

## 🚀 快速开始

### 1. 准备 API Key

到 [DashScope 控制台](https://dashscope.console.aliyun.com/) 申请 API Key(qwen-plus + text-embedding-v3 都有新人免费额度)。

```bash
export DASHSCOPE_API_KEY=sk-xxxxxxxxxxxxxxxx
```

### 2. 打包

需要 **JDK 17+** 与 **Maven 3.8+**。

```bash
mvn clean package -DskipTests
```

> ⚠️ 因为 MCP server 作为子进程启动,**必须先打 fat jar 再用 `java -jar` 跑**——`mvn exec:java` 模式下 `java.class.path` 不完整,子进程会找不到 main class。

### 3. 五种用法

```bash
# 仅看今天 AI/编程/中文大众热点(不调用 LLM,~5s,5 个源并发)
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar --trends

# 交互式选题:出 3-5 条建议,Phase 1 跑完后停下来问你选哪条
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar --suggest
#   ↳ 看到 ">>> 选哪一条进入生成?  输入 [1-N] 写, 输入 q 或回车退出: "
#     输 "1"  → Phase 2 启动:bootstrap 完整流水线 → 生成 → 7 阶段评分
#     输 "q" 或回车 → 退出,Phase 2 的重型 bootstrap 完全跳过

# 非交互一条龙:自动选 #1(适合脚本 / CI 场景)
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar --suggest --auto

# 自己指定话题,生成 + 评分
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar \
  --generate "AI 应用研发 vs 算法岗，2026 年到底该投哪个" --auto

# 评分内置示例文案(故意含违禁词)
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar --sample

# 评分自定义文案
java -jar target/agentscope-java-demo-1.0.0-SNAPSHOT.jar \
  "标题：xxx" "正文：xxx" "标签：#a #b #c" --auto
```

`--auto` = HITL 自动放行;否则高风险违禁词会停下来交互式询问。

### 4. 输出样例(`--suggest`)

```
🎯 今日选题建议
═══════════════════════════════════════════════════════
整体调性: AI 工具链与认知负荷议题集中爆发,本地化/效率/心理阻滞三线并行

【1】[预期爆款分 92/100]  Local AI 成为标配，留学生如何用轻量设备完成大厂AI岗技术验证？
    标题: 0 独立显卡 → 阿里AI岗终面！我用MacBook跑通RAG全流程⚡评论扣【本地】领prompt模板
    切入: 抓住'Local AI'高热度(1481分)与留学生硬件受限痛点...
    受众: 在校求职党   套路: <对比反差> + <身份>(留学生/ENFP/0 经验)
    来源: Local AI needs to be the norm
          https://unix.foo/posts/local-ai-needs-to-be-norm/

【2】[预期爆款分 87/100]  ChatGPT 5.5 Pro上线后，留学生如何用它应对时差面试...
    标题: 凌晨3:17面字节AI应用岗｜用ChatGPT 5.5 Pro写完算法题后，HR说'你比我们实习生还快'💡收藏！
    ...
```

---

## 📁 项目结构(按 AgentScope core/extensions 风格组织)

```
agentscope_java_demo/
├── pom.xml
├── README.md
└── src/main/
    ├── java/com/example/xhs/
    │   ├── core/                                  ← 框架内核
    │   │   ├── ModelFactory.java                  # DashScope qwen-plus 工厂
    │   │   └── XhsPost.java                       # 共享的小红书文案输入模型
    │   ├── extensions/                            ← 8 个可选扩展模块
    │   │   ├── profile/                            ← 创作者画像扩展
    │   │   │   ├── CreatorProfile.java
    │   │   │   ├── CreatorProfileLoader.java
    │   │   │   └── CreatorProfileTool.java          # 4 个 @Tool
    │   │   ├── rag/                                ← RAG 扩展(双知识库)
    │   │   │   ├── ViralNotesKnowledgeBase.java    # 外部爆款库(30 条 AI/求职/留学)
    │   │   │   └── CreatorPostsKnowledgeBase.java  # 博主历史库(6 条真实)
    │   │   ├── scoring/                            ← 评分流水线扩展
    │   │   │   ├── ScoreCard.java                  # 7 维度评分
    │   │   │   ├── ScoreReport.java
    │   │   │   └── ScoringAgents.java              # 7 个 Agent 工厂
    │   │   ├── generation/                         ← 文案生成扩展
    │   │   │   ├── PostDraft.java                  # Structured Output 初稿模型
    │   │   │   └── GenerationAgents.java
    │   │   ├── trends/                             ← 热点 + 选题建议扩展(NEW)
    │   │   │   ├── source/
    │   │   │   │   ├── TrendSource.java
    │   │   │   │   ├── HackerNewsSource.java       # 官方 Firebase API
    │   │   │   │   └── GithubTrendingSource.java   # HTML scrape
    │   │   │   ├── TrendItem.java
    │   │   │   ├── TrendsAggregator.java           # 并发拉取+去重+超时
    │   │   │   ├── TrendsTool.java                 # @Tool: get_today_trends
    │   │   │   ├── TopicSuggestion.java
    │   │   │   ├── TopicSuggestionList.java        # Structured Output 目标
    │   │   │   └── TopicSuggesterAgents.java       # Suggester agent 工厂
    │   │   ├── memory/                             ← 长期记忆扩展
    │   │   │   ├── UserPreference.java
    │   │   │   └── FileBasedLongTermMemory.java
    │   │   ├── mcp/                                ← MCP 合规扩展
    │   │   │   ├── ComplianceMcpServer.java
    │   │   │   └── ComplianceMcpClient.java
    │   │   └── hooks/                              ← Hook 扩展
    │   │       ├── AuditHook.java
    │   │       └── HumanInTheLoopHook.java
    │   └── app/                                    ← 应用层编排
    │       └── XhsScorerApplication.java           # main,5 种模式
    └── resources/
        ├── creator/                                ← 创作者数据
        │   ├── creator_profile.json                # 定位+粉丝画像+爆款套路+发布策略
        │   └── creator_past_posts.json             # 6 篇真实历史笔记(供 RAG)
        ├── viral_notes.json                        # 30 条 AI/求职/留学垂类爆款样本
        ├── banned_words.json                       # 5 类违禁词库
        ├── sample_input.txt                        # 内置测试文案
        └── simplelogger.properties
```

---

## 👤 博主画像数据(`creator/creator_profile.json`)

是这个项目"为这位博主服务"的核心。包含 4 个块:

1. **`account_positioning`** — 一句话定位、核心身份标签、**内容支柱及其权重**、调性、差异化卖点
2. **`audience_demographics`** — 性别/年龄分布、TOP 城市、核心受众一句话画像、**子受众群体及其需求**
3. **`winning_patterns`** — 标题公式、钩子手法、**必须包含 / 必须避免**清单
4. **`publishing_strategy`** — 发布配比、最佳时段、常用 tag 模板

它通过两条路径影响 Agent 行为:

- **路径 A:Prompt 注入** — `CreatorProfile.toPromptBlock()` 编译出一段紧凑的中文 briefing,挂在 Scorer / Rewriter / Generator / TopicSuggester 的 system prompt 末尾。
- **路径 B:Tool 调用** — `CreatorProfileTool` 把同一份数据按 `positioning / audience / patterns / strategy` 切成 4 个 `@Tool`,让 Agent 在 ReAct 推理时按需拉取,降低 token 占用。

修改这份 JSON,整个流水线的行为(打分严苛度、改写口吻、生成话题切入角度、热点选题策略)都会同步变化——**不需要改一行 Java 代码**。

---

## 🔥 热点数据源(`extensions/trends/source/`)

`--trends` / `--suggest` 都靠这里。当前内置 **5 个免费、无需 key** 的源,覆盖中/英文 + 技术/大众两条主线:

| 源 | 接入方式 | 用途 | 实现 |
|---|---|---|---|
| **HackerNews** | 官方 [Firebase API](https://github.com/HackerNews/API),无 auth | 英文 AI/技术高赞讨论 | [`HackerNewsSource`](src/main/java/com/example/xhs/extensions/trends/source/HackerNewsSource.java) |
| **GitHub Trending** | HTML scrape (无官方 API) | 当日热门 AI/CS repo | [`GithubTrendingSource`](src/main/java/com/example/xhs/extensions/trends/source/GithubTrendingSource.java) |
| **微博热搜** | [`60s.viki.moe/v2/weibo`](https://github.com/vikiboss/60s) 开源公共镜像 | 中文大众情绪、突发事件,**给中文博主接地气** | [`SixtySecondsHotListSource`](src/main/java/com/example/xhs/extensions/trends/source/SixtySecondsHotListSource.java) |
| **知乎热榜** | 同上,`/v2/zhihu` | 中文深度议题(教育、就业、行业评论) | 同上类,不同参数 |
| **DEV.to** | 官方 [Forem API](https://developers.forem.com/api/v1)`?tag=ai&top=1` | 英文实战 AI/dev 长文,补足 HN 之外的视角 | [`DevToSource`](src/main/java/com/example/xhs/extensions/trends/source/DevToSource.java) |

5 个源**并发拉取**,12 秒全局超时,**任一源挂掉不影响整体**(`TrendsAggregator` 用 `CompletableFuture` + 异常吞咽)。HN 内置 AI 关键词过滤(`gpt`/`llm`/`agent`/`claude`/`cursor`/`anthropic`/`huggingface`/...),不让无关高赞污染受众;GitHub Trending 在解析不到 stars 时**用排名兜底**,保证榜首 repo 总能上桌;`SixtySecondsHotListSource` 自动归一化 `hot_value` 数值 / `"1729 万热度"` 字符串两种 schema。

**想再加源?** 实现 `TrendSource` 接口的两个方法即可,把它丢进 `XhsScorerApplication.buildTrendsAggregator()` 的 source 列表就行——常见可选:

- **arXiv**:官方 RSS,免费 — 拉今日 AI 论文标题给"论文翻译/解读"赛道用
- **Reddit r/MachineLearning / r/cscareerquestions**:Reddit 官方 JSON 接口,留学求职话题密度高
- **抖音/小红书热搜**:**需付费**接入灰豚 / 千瓜 / 蝉小红 等数据 API
- **B 站 / 36 氪 / 头条**:`60s.viki.moe` 也覆盖,把 `SixtySecondsHotListSource("bili", "bili")` 加进去即可

---

## 🏗  架构关键决策

### 为什么 `--trends` 不调用 LLM,而 `--suggest` 调用?

`--trends` 是纯数据展示,LLM 加进来只会浪费成本和等待时间。`--suggest` 才是"决策":把杂乱的 30 条 HN/GH 标题和**博主画像**做交叉、改造、排序、引用,这是 LLM 真正发挥价值的环节。两者分开就是分开成本和加速反馈循环。

### 为什么 `--suggest` 把启动拆成 Phase 1 / Phase 2?

`--suggest` 现在是**交互式**:出完建议会停下来等你选号。如果一上来就把双 RAG + MCP + Plan + 长期记忆全 bootstrap 完,**用户只看建议就走人的场景白白多花 15+ 秒**。所以拆两段:

- **Phase 1**(必跑,~3-5s 基础设施 + ~30s LLM)— 仅构建**博主历史 RAG** + 热点聚合器,跑 `TopicSuggester` 出建议。
- **Phase 2**(条件跑,~15s 基础设施 + ~2min LLM)— **只在用户选号后**才构建**爆款 RAG**、启动 **MCP 服务**、初始化 **PlanNotebook + LongTermMemory**,然后跑生成 + 7 阶段评分。

这是典型的"按需付费":你选 q 退出就 0 成本退出,选号才付完整链路的代价。`--auto` 跳过交互直接进 Phase 2,等价于旧 `--suggest-and-write`。

### 为什么 ScoreCard 加 `personaFitScore` 维度?

通用 6 维度对所有博主一视同仁,但同一篇"种草口红"的文案对美妆博主可能 50 分,对程序员博主就是 0 分——**不评估「契合度」就不可能给出有意义的反馈**。新增的 `personaFitScore` 让 Scorer 必须先调 `CreatorProfileTool` 才能打分。

### 为什么用两个 RAG 知识库,而不是一个?

- 外部库(`viral_notes.json`,30 条 AI/求职/留学垂类)给 Retriever 用 — 提供"垂类爆款套路"的**横向**参考。
- 博主历史库(`creator_past_posts.json`,6 条真实)给 Generator 和 Suggester 用 — 提供**风格连续性**的**纵向**参考,避免"为博主创作"实则风格漂移。

### 为什么手动编排,而不用 SequentialPipeline?

`SequentialPipeline` 的契约是 `Mono<Msg>` → `Mono<Msg>`,但 Scorer、Reporter、Generator、Suggester 都通过 `agent.call(Msg, Class)` 强类型化输出 POJO,与之不兼容。

### 为什么 MCP server 是 Java 子进程?

`mcp-core` Java SDK 自带 server 端实现,无外部语言依赖。客户端 `McpClientBuilder.stdioTransport("java", "-cp", classpath, ServerMain)` 启动子进程并继承父进程 classpath——**所以必须打 fat jar 跑**。

### 关于依赖版本:MCP 锁在 0.17.0

`pom.xml` 里 `mcp.version=0.17.0`,因为 AgentScope 1.0.12 调用了 `McpJsonMapper.getDefault()`,这个方法在 0.18.x 被删除。升 0.18 会 `NoSuchMethodError`。

### 关于爬小红书

**强烈不建议**:小红书反爬极严,你自己就是博主,封号风险极高。**用付费数据 API**(灰豚 / 千瓜 / 蝉小红)做真实博主数据落库,把 `viral_notes.json` 升级成真实爆款样本,是更安全的路径。

---

## 🔧 常见自定义

- **换博主画像**:直接编辑 `src/main/resources/creator/creator_profile.json`(以及 `creator_past_posts.json`),重新打包即可。**代码不需要改**。
- **加新热点源**:实现 `TrendSource` 接口,加进 `buildTrendsAggregator()` 的 source 列表。
- **换模型**:在 [`ModelFactory`](src/main/java/com/example/xhs/core/ModelFactory.java) 改成 `OpenAIChatModel` / `AnthropicChatModel` / `OllamaChatModel`,**记得同时换 formatter**。
- **加新评分维度**:在 [`ScoreCard`](src/main/java/com/example/xhs/extensions/scoring/ScoreCard.java) 加字段 + `@JsonPropertyDescription`,同步更新 `totalScore()` 和 `viralProbability()`。
- **接真知识库**:把两个 `KnowledgeBase` 里的 `InMemoryStore` 换成 `MilvusStore` / `QdrantStore` / `PgVectorStore` / `ElasticsearchStore`(都是 AgentScope 自带的)。
- **加更多 MCP 工具**:在 `ComplianceMcpServer` 里再 `tools(...)` 注册一个 `SyncToolSpecification`。
- **接真长期记忆**:把 `FileBasedLongTermMemory` 换成 `BailianLongTermMemory` 或 `Mem0LongTermMemory`。

---

## 🧪 验证 Long-term Memory 在工作

跑两次任何带评分的模式,然后:

```bash
cat ~/.xhs-scorer/user-default.json
```

应该能看到 `submissionCount` 累加,`historyHighlights` 追加最近的提交摘要——证明跨 JVM 运行的记忆持久化是真的。

---

## 📚 延伸阅读

- AgentScope Java 文档: https://java.agentscope.io/
- AgentScope Java 源码: https://github.com/agentscope-ai/agentscope-java
- MCP 协议: https://modelcontextprotocol.io/
- HackerNews API: https://github.com/HackerNews/API

---

## License

Apache License 2.0
