# EICS v2.0 纯 Java 架构方案报告

> 基于 v1.0（SpringBoot + Rasa + SpringAI RAG）的实践经验，提出全 Java 技术栈重构方案。

---

## 一、v1.0 的架构问题

| 问题 | 影响 |
|------|------|
| Python/Rasa 与 Java 异构部署 | Docker 镜像两套、依赖两套、调试两套 |
| Rasa 3.6 开源版已停更 | 2024 年后无新版本，社区萎缩 |
| DIET 小模型需持续标注训练 | 每次加意图都要重新标注→训练→评估 |
| NLU 格式迁移成本高 | Markdown→YAML、FormAction→声明式，每次大版本都要改 |
| 环境问题频发 | `jieba` 安装、`Python 3.10` 限定、pip 源不可用 |

结论：**对话引擎是唯一需要 Python 的组件，而 2026 年的大模型已经可以替代它**。

---

## 二、v2.0 技术架构

### 2.1 技术栈

| 层 | 技术 | 说明 |
|----|------|------|
| 框架 | Java 21 + Spring Boot 3.3+ | 长周期 LTS |
| AI 编排 | Spring AI 1.0 GA | ChatClient、Tool Calling、VectorStore 统一 API |
| 对话引擎 | **LLM Function Calling** | 替代 Rasa，大模型自主决策意图+填槽 |
| 状态机兜底 | Spring State Machine 或自研 | LLM 不稳定时降级使用 |
| RAG | Spring AI + Milvus 2.4 | 继承 v1.0，无需改动 |
| LLM | Qwen-Max / DeepSeek-V3 | 国产模型，成本可控 |
| 前端 | Vue 3 + Element Plus | 继承 v1.0 组件库 |
| 部署 | Docker Compose | 全 Java，一个 Dockerfile |

### 2.2 架构分层

```
┌─────────────────────────────────────────┐
│              Vue 3 前端                   │
│   ChatView  │  AdminLayout (5 页面)      │
└──────────────┬──────────────────────────┘
               │ REST + WebSocket
┌──────────────▼──────────────────────────┐
│        Spring Boot 3.3 (Java 21)        │
│                                          │
│  ┌────────────┐  ┌────────────────────┐ │
│  │ RAG 模块   │  │ 对话引擎 (新核心)   │ │
│  │ - 文档解析 │  │ - IntentResolver   │ │
│  │ - 向量检索 │  │ - SlotFiller       │ │
│  │ - LLM 生成 │  │ - FormStateMachine │ │
│  └────────────┘  └────────────────────┘ │
│                                          │
│  ┌────────────┐  ┌────────────────────┐ │
│  │ 工单模块   │  │ 坐席模块           │ │
│  └────────────┘  └────────────────────┘ │
└──────────────┬──────────────────────────┘
               │
┌──────────────▼──────────────────────────┐
│    中间件: MySQL / Redis / Milvus / MinIO │
└─────────────────────────────────────────┘
```

---

## 三、核心创新：LLM 驱动的对话引擎

### 3.1 设计原理

v1.0 的 Rasa 做了三件事：

```
用户消息 → [意图识别] → [实体提取] → [对话状态机: 该问什么槽位] → 回复
```

v2.0 把这全部交给 LLM 的 **Function Calling**：

```
用户消息 → LLM 推理 → ①该调哪个函数 ②函数参数填什么 → API → 回复
```

本质区别：Rasa 需要**训练模型**学会意图+实体，LLM 天生**理解语义**。

### 3.2 核心代码结构

```java
// 对话引擎 — 替代 Rasa 的全部功能
@Service
public class DialogueEngine {

    private final ChatClient chatClient;

    // 定义工具 = Rasa 的 actions
    @Tool(description = "搜索知识库")
    public String searchKnowledge(String question) { ... }

    @Tool(description = "创建工单。当用户请求报修/IT支持时调用。" +
            "需要收集: 手机号(11位)、问题类型(硬件故障/软件问题/网络问题/权限申请/其他)、故障描述")
    public String createTicket(
            @ToolParam(description = "11位手机号") String phone,
            @ToolParam(description = "问题类型") String issueType,
            @ToolParam(description = "故障描述") String faultDescription) { ... }

    @Tool(description = "转人工坐席")
    public String transferToHuman() { ... }

    // 核心方法：一次调用完成意图识别+实体提取+对话决策
    public String handle(String userMessage, String sessionId) {
        return chatClient.prompt()
            .system("""
                你是 EICS 智能客服。规则：
                1. FAQ 问题 → 调用 searchKnowledge
                2. 报修/工单 → 分步骤收集信息再调用 createTicket
                   如果缺少手机号→问手机号
                   如果缺少问题类型→展示选项让用户选
                   如果缺少故障描述→让用户描述
                   全部齐全→调用 createTicket
                3. 转人工请求 → 调用 transferToHuman
                4. 闲聊 → 友好回复引导到业务
                """)
            .user(userMessage)
            .tools(this)  // 注入带 @Tool 的方法
            .call()
            .content();
    }
}
```

**LLM 自动完成了 Rasa 的全部工作**：
- "提交工单" → LLM 知道要调 `createTicket`，但参数不全 → 问用户"手机号？"
- "138xxxx" → LLM 知道这是在回答上一个问题 → 填 phone=138xxxx，继续问"问题类型？"
- "硬件故障" → 填 issueType，继续问"故障描述？"
- "电脑蓝屏" → 全了 → 调 `createTicket("138xxxx","硬件故障","电脑蓝屏")`

### 3.3 状态机兜底（LLM 不稳定时降级）

```java
@Component
public class FormStateMachine {

    private final Cache<String, FormState> states = 
        Caffeine.newBuilder().expireAfterWrite(30, TimeUnit.MINUTES).build();

    public record FormState(String currentSlot, Map<String,String> filledSlots) {}

    public String handle(String sessionId, String userMessage) {
        FormState state = states.get(sessionId, k -> 
            new FormState("phone", new HashMap<>()));

        // 尝试用 LLM 提取实体
        Map<String,String> extracted = llmExtractEntities(userMessage);

        // 填槽
        if (extracted.containsKey(state.currentSlot)) {
            state.filledSlots.put(state.currentSlot, 
                extracted.get(state.currentSlot));
            state = advanceSlot(state);
        }

        if (allFilled(state)) {
            // 调用 createTicket API
            return createOrder(state.filledSlots);
        }

        return askForSlot(state.currentSlot);
    }
}
```

少数情况下 LLM 输出不稳定，状态机接管保证表单能走完。

---

## 四、模块变更对比

| 模块 | v1.0 (当前) | v2.0 (纯 Java) |
|------|-----------|----------------|
| 意图识别 | Rasa DIET (需训练) | LLM Function Calling (零训练) |
| 实体提取 | DIET + RegexFeaturizer | LLM 结构化输出 |
| 多轮填槽 | Rasa FormAction | LLM 自主决策 + Java 状态机兜底 |
| 知识库问答 | SpringAI RAG (不变) | SpringAI RAG (不变) |
| 文档解析 | Tika (不变) | Tika (不变) |
| 向量存储 | Milvus (不变) | Milvus (不变) |
| 坐席管理 | Java (不变) | Java (不变) |
| 工单 CRUD | Java (不变) | Java (不变) |
| 部署 | Docker × 3 服务 | **Docker × 1 服务** |
| 代码语言 | Java + Python | **纯 Java** |

### 4.1 删掉的组件

| 组件 | 原因 |
|------|------|
| `eics-rasa/` 整个目录 | LLM 替代 |
| `RasaClient.java` | 不再需要调 Rasa HTTP |
| `actions.py` | Function Calling 替代 |
| `config.yml / domain.yml / nlu.yml / rules.yml` | 不再需要训练配置 |
| `models/*.tar.gz` | 不再需要 NLU 模型文件 |
| `start.sh` | 不再需要 Rasa 启动脚本 |
| Rasa Docker 镜像 | 不再需要 |

### 4.2 新增的组件

| 组件 | 用途 |
|------|------|
| `DialogueEngine.java` | LLM Function Calling 对话引擎 |
| `FormStateMachine.java` | 多轮表单状态机兜底 |
| `IntentTools.java` | @Tool 方法集合（知识库/工单/转人工） |
| `dialogue-cache.yml` | 对话状态 Redis 缓存配置 |

---

## 五、成本分析

### 5.1 LLM Token 成本

| 场景 | Token/次 | 单价 (Qwen-Max) | 单次成本 |
|------|---------|-----------------|---------|
| FAQ 问答 | ~800 tokens | ￥0.04/1K | ￥0.032 |
| 工单提交（4轮对话） | ~2000 tokens | ￥0.04/1K | ￥0.08 |
| 简单问候 | ~200 tokens | ￥0.04/1K | ￥0.008 |

月均 1000 次对话 ≈ **￥50-100**。

### 5.2 运维成本

| 项目 | v1.0 | v2.0 |
|------|------|------|
| 服务数量 | 3 (Java + Rasa Core + Rasa Action) | **1 (纯 Java)** |
| Docker 镜像 | 2 个 (Java + Rasa) | **1 个** |
| NLU 迭代 | 标注→训练→评估→部署 | **零** |
| Python 环境问题 | jieba/pip/版本冲突 | **零** |
| 招聘要求 | Java + Python | **Java** |

---

## 六、实施计划

### 第一阶段：核心对话引擎 (3天)
- 引入 Spring AI 1.0 GA + Tool Calling 配置
- 实现 `DialogueEngine.java`（FAQ + 工单 + 转人工）
- 删除 Rasa 依赖（`RasaClient.java`, `pom.xml` rasa 配置）

### 第二阶段：状态机兜底 (2天)
- 实现 `FormStateMachine.java`
- Redis 对话状态持久化
- LLM 不稳定时自动降级到状态机

### 第三阶段：前端适配 (2天)
- ChatView → 对话引擎 WebSocket 对接
- 按钮快捷回复（问题类型选择）
- 删除 Rasa 相关的前端调用（`sendToRasa` 等）

### 第四阶段：测试与优化 (2天)
- 端到端测试 3 条核心链路
- LLM Prompt 优化
- 降级场景测试

**总计：约 9 个工作日**

---

## 七、风险与对策

| 风险 | 对策 |
|------|------|
| LLM 输出不稳定（填错槽位） | 状态机兜底，关键字段正则校验 |
| LLM API 超时 | 3 次重试 + 降级话术（"请稍后重试"） |
| 对话成本不可控 | `max-tokens` 限制 + 缓存常见 FAQ 答案 |
| 内网无法调 LLM | ①部署私有 Qwen ②方案 C 蒸馏小模型（备选） |
| 知识库幻觉（编造工单号） | Tool Calling 强制调 API，LLM 不生成编号 |

---

## 八、结论

v1.0 的 Rasa 方案在 2019 年是正确选择，但到 2026 年，LLM Function Calling 已经成熟到可以替代它。核心收益：

1. **去掉 Python 依赖** — 一个 JAR 包部署全部
2. **零 NLU 训练** — 不用标注、不用训练、不用评估
3. **更智能** — LLM 能理解 Rasa DIET 永远学不会的表达
4. **更简单** — 新增业务只需加一个 `@Tool` 方法
