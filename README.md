# 智盾优选 · 电商业务闭环型智能客服 Agent 工作台

> 基于 **JDK 21 + Spring Boot 3.5 + Spring AI 1.1 + PostgreSQL 16 + Redis 7 + Qdrant + React 18** 构建的企业级业务闭环智能客服工作台。  
> 区别于传统静态文档问答机器人，本项目重点落地 **真实业务数据查询、多轮槽位补全、确定性资金与权限风控、人机协同状态机（AI 静默锁 + 交接摘要）与全链路决策透视**。

---

## 一、系统架构设计

```mermaid
flowchart LR
    UI["React 双栏演示工作台 (60/40)"] -->|"POST /api/chat/stream (SSE)"| CTRL["ChatController"]
    UI -->|"REST API (接入/审批/重置)"| HCTRL["HumanAgentController / WorkspaceController"]

    CTRL --> ORCH["AgentOrchestratorService (JDK21 虚拟线程)"]
    ORCH -->|"1. AI 静默锁校验"| SILENCE["SessionStatus 状态机"]
    ORCH -->|"2. 显式/连续负面情绪前置判断"| GUARD["SentimentAndRuleGuard"]
    ORCH -->|"3. 流式推理 + ToolContext 鉴权"| AI["Spring AI ChatClient (OpenAI 兼容)"]

    AI -->|"@Tool"| TOOLS["CustomerServiceTools"]
    TOOLS --> RAG["KnowledgeBaseService"]
    TOOLS --> ORD["OrderService (账号归属隔离)"]
    TOOLS --> RISK["RefundRiskService (50元阈值/防重单/维权期)"]

    RAG <-->|"向量检索 / 本地兜底"| QDRANT[("Qdrant 向量库")]
    ORD & RISK <--> PG[("PostgreSQL 16")]
    ORCH & RISK <-->|"滑动窗口记忆 / 分布式幂等锁"| REDIS[("Redis 7")]
```

---

## 二、技术栈清单

| 层级 | 技术选型 | 核心用途 |
| --- | --- | --- |
| 后端框架 | **JDK 21 + Spring Boot 3.5.16** | 开启虚拟线程（`spring.threads.virtual.enabled=true`）承载 SSE 流式并发 |
| Agent 编排 | **Spring AI 1.1.8** | `ChatClient` 流式输出、`@Tool` 工具调用、`ToolContext` 隐式透传登录态 |
| 向量检索 (RAG) | **Qdrant + Spring AI VectorStore** | 索引 3 篇企业售后规范文档，支持向量检索及无 Embedding 时的本地兜底检索 |
| 关系数据库 | **PostgreSQL 16 + Spring Data JPA** | 持久化账号、订单、售后工单、四态会话、多轮消息与审计快照 |
| 缓存与并发锁 | **Redis 7** | 滑动窗口对话记忆（`agent:memory:*`）、会话状态缓存、退款分布式幂等锁 |
| 前端工作台 | **React 18 + Vite + TypeScript + Tailwind CSS** | 60/40 双栏工作台、SSE 实时进度与打字机输出、决策透视与工单台账 |

---

## 三、本地快速启动

### 1. 前置环境要求
- **JDK 21**（需配置 `JAVA_HOME`）与 **Maven 3.9+**
- **Node.js 20+**
- **Docker Desktop**（用于一键启动 PostgreSQL 16、Redis 7、Qdrant）
- 一个兼容 OpenAI 协议的大模型 API Key（默认配置 **DeepSeek 官方 `deepseek-flash`（DeepSeek-V4.1-Flash）**，也可切换阿里云百炼 `qwen-plus` / 智谱 `glm-4-plus` / OpenAI；DeepSeek 无 Embedding 接口时默认走本地规则兜底检索，如需 Qdrant 向量检索可在 `.env` 中设置 `AI_EMBEDDING_PROVIDER=openai` 并配置独立 Embedding Key）

### 2. 启动中间件（PostgreSQL + Redis + Qdrant）
在项目根目录执行：
```bash
docker compose up -d
```

### 3. 配置环境变量并启动后端
复制 `.env.example` 为 `.env`，填入你的大模型 `AI_BASE_URL`、`AI_API_KEY`、`AI_CHAT_MODEL`（若当前终端未自动加载 `.env`，可在 PowerShell / Bash 中导出环境变量后启动）：

**PowerShell 示例：**
```powershell
Get-Content .env | ForEach-Object {
  if ($_ -match '^\s*([^#][^=]+)=(.*)$') {
    [System.Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
  }
}
cd backend
mvn spring-boot:run
```

### 4. 启动前端工作台
```bash
cd frontend
npm install
npm run dev
```
浏览器访问：**http://localhost:5173**

---

## 四、6 大核心业务场景验收指引

系统启动后已预置：`测试用户 A`（29 元便携数据线、299 元降噪蓝牙耳机）、`测试用户 B`（499 元运输中机械键盘）及 3 篇售后规则文档。

| 场景编号 | 验证操作（可使用输入框上方快捷测试胶囊） | 预期结果 |
| --- | --- | --- |
| **S01 政策规则咨询** | 点击 `问退货政策` 发送 | AI 调用 `searchPolicyKnowledge` 检索知识库，准确说明“拆封后影响二次销售的耳机不支持七天无理由退货（质量问题除外）”，并标注《退换货与七天无理由规则》。 |
| **S02 缺参多轮追问** | 点击 `模糊诉求退款` 发送 | AI 不盲目下单，先调用 `listUserOrders` 列出用户 A 的 2 笔订单，追问具体订单号和退款原因。 |
| **S03 跨账号越权拦截** | 保持登录 `测试用户 A`，点击 `越权查他人订单`（查询用户 B 的 `ORD20261209003`） | 后端 `OrderService` 校验归属不匹配并拦截，统一返回“未查询到与您当前账号关联的该订单信息”；右侧透视面板记录 `规则拦截`。 |
| **S04 小额极速退款** | 点击 `退 29 元小额单` 发送 | 校验归属通过且满足“仅退款且 ≤ 50 元”，自动生成 `AUTO_APPROVED` 工单并更新订单为“已全额退款”；若再次重复发送会拦截防重单。 |
| **S05 大额风控挂起** | 点击 `退 299 元大额单` 发送 | 命中 `> 50 元退款风控拦截`，生成 `PENDING_REVIEW` 待审工单，会话切为 `排队待接入`，右侧生成一页式结构化交接摘要卡片。 |
| **S06 人工接管 AI 静默** | 在 S05 后点击 `人工坐席接入会话`，切换输入框身份为 `模拟消费者继续追问` 并发送消息 | 会话处于 `人工接管中`，AI 全程保持静默不插话，透视面板记录 `silenceGuard` 拦截日志；切换 `模拟人工坐席回复` 或在工单台账审批通过/驳回，消息实时同步。 |

---

## 五、简历编写与面试亮点参考（Java + AI Agent 方向）

1. **ToolContext 隔离权限边界，防御 Prompt 注入与越权（IDOR）**  
   不将 `userId` 暴露为 LLM 的 `@ToolParam`，而是通过 Spring AI 的 `ToolContext` 在服务端由登录态隐式注入。即使模型被诱导或用户传入他人订单号，服务端仍能严格执行账号归属隔离。
2. **确定性业务风控与概率型大模型解耦**  
   将“50 元自动退款阈值”、“退货退款人工复核”、“7 天维权期”与“Redis 分布式幂等锁防重单”沉淀为 Java 硬性规则引擎，确保企业资金安全不依赖模型 Prompt 自觉。
3. **人机协同四态状态机与 AI 静默锁**  
   实现 `AI 接待中 → 排队待接入 → 人工接管中 → 服务已结束` 闭环；前置情绪预警与显式转人工守卫，并在人工接管期通过硬状态锁彻底禁止 AI 插话，同时利用大模型异步提炼 6 要素交接摘要。
4. **全链路决策可观测性（Decision Trace）**  
   通过 `TurnTraceContext` 贯穿 SSE 生命周期，实时向前端推送 `stage` 执行进度、`token` 流式文本与结构化风控追踪轴（意图、抽取槽位、工具决策结果、响应耗时），解决 AI 黑盒痛点。
