# EICS V1.0 — Enterprise Integrated Customer Service System

> ⚠️ **此仓库已归档，只读。**  
> V2.0 使用纯 Java 技术栈全面重写，移除 Rasa 依赖，新增 SLA 监控、满意度评价、企业级管理后台等功能。  
> 👉 请访问 [EICS V2.0](https://github.com/yourname/eics) 获取最新版本。

企业一体化智能客服系统，基于 **SpringBoot 3.3 + SpringAI + Rasa 3.6 + Milvus + Vue 3** 搭建的私有化智能客服平台。

- 🤖 **RAG 知识库问答**：基于 Milvus 向量检索 + LLM 生成答案，附带文档溯源
- 📋 **多轮对话工单**：Rasa 表单自动收集信息（手机号 / 问题类型 / 故障描述），自动创建工单
- 🔁 **AI 转人工坐席**：无缝转接 + WebSocket 实时聊天 + 会话留存审计
- 📊 **坐席管理后台**：工作台总览 / 会话管理 / 工单管理 / 知识库管理 / 坐席管理

全链路私有化部署，**无第三方大模型数据泄露风险**。

---

## 技术栈

| 层 | 技术 |
|---|------|
| 后端 | Java 17 · SpringBoot 3.3 · SpringAI 1.0 · MyBatis-Plus |
| AI 引擎 | Rasa 3.6 (DIET NLU) · SpringAI RAG (Milvus + LLM) |
| 前端 | Vue 3 · Element Plus · Vite · Pinia |
| 数据库 | MySQL 8.0 · Redis 7 · Milvus 2.4 · MinIO |
| 部署 | Docker Compose · Nginx |

---

## 快速启动

### 1. 启动中间件

```bash
cd docker
docker compose up -d mysql redis etcd minio-milvus milvus minio
```

### 2. 启动 Java 后端

```bash
cd eics-server
mvn clean package -DskipTests
java -jar target/eics-server-1.0.0-SNAPSHOT.jar
```

### 3. 训练并启动 Rasa

```bash
cd eics-rasa
# 训练模型
docker run --rm -v %cd%:/app --user root --entrypoint bash rasa/rasa:3.6.2 -c "pip install jieba -q && rasa train"
# 启动服务（Core 5005 + Action 5055）
docker run --rm -v %cd%:/app -p 5005:5005 -p 5055:5055 ^
  -e REDIS_HOST=host.docker.internal -e REDIS_PORT=6379 -e REDIS_PASSWORD=eics_redis_2024 ^
  -e JAVA_BACKEND_URL=http://host.docker.internal:8080/api/v1 ^
  --user root --entrypoint bash rasa/rasa:3.6.2 ^
  -c "pip install jieba -q && rasa run actions --port 5055 & sleep 5 && rasa run --enable-api --cors '*' --port 5005"
```

### 4. 启动前端

```bash
cd eics-web
npm install
npm run dev
```

### 5. 访问

| 页面 | 地址 |
|------|------|
| 用户聊天 | http://localhost:3000 |
| 坐席登录 | http://localhost:3000/login |
| 坐席后台 | http://localhost:3000/admin/dashboard |
| API 文档 | http://localhost:8080/swagger-ui.html |

> 默认坐席账号：`admin` / `admin123`

---

## 项目结构

```
EICS/
├── eics-server/          # Java 业务中台
│   └── src/main/java/com/eics/
│       ├── controller/   # REST 接口
│       ├── service/      # 业务逻辑
│       ├── entity/       # 数据实体
│       ├── mapper/       # MyBatis-Plus
│       ├── auth/         # JWT 认证
│       ├── security/     # 敏感词过滤
│       ├── websocket/    # WebSocket 消息网关
│       └── config/       # 配置（CORS/MyBatis/OpenAPI/Retry）
├── eics-rasa/            # Rasa 对话引擎
│   ├── data/             # NLU 训练数据 + 规则
│   ├── actions/          # 自定义 Action（RAG/工单/转人工）
│   ├── models/           # 训练好的模型
│   └── domain.yml        # 意图/实体/槽位/响应/表单
├── eics-web/             # Vue 3 前端
│   ├── src/views/        # 页面
│   │   ├── ChatView.vue  # 用户聊天窗口
│   │   ├── LoginView.vue # 登录页
│   │   └── admin/        # 坐席后台（7 个页面）
│   ├── src/components/   # 通用组件
│   ├── src/layouts/      # AdminLayout 布局
│   ├── src/stores/       # Pinia 状态管理
│   └── src/api/          # API 客户端
└── docker/               # Docker Compose + SQL 初始化
```

---

## 核心业务流程

### RAG 知识库问答
```
用户提问 → Rasa NLU 识别 faq_ask 意图
        → Action 调用 Java RAG 接口
        → Milvus 混合检索 + LLM 生成答案
        → 返回前端（附带参考文档溯源）
```

### 多轮对话工单
```
用户点击「提交工单」 → Rasa 激活工单表单
                  → 追问手机号（正则校验）
                  → 追问问题类型（按钮选择）
                  → 追问故障描述
                  → Action 调用 Java 创建工单
                  → 返回工单编号
```

### 转人工坐席
```
用户点击「转人工」 → Rasa 触发 transfer Action
                → Java 创建 WAITING 会话
                → 坐席接入 → WebSocket 实时聊天
                → 坐席关闭 → 通知 Rasa 重置对话
                → 用户回到机器人模式
```

---

## License

MIT
