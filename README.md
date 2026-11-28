# Mini Enterprise Agent Platform

一个可运行、可讲清的最小 Agent 运行时：**意图分析 → 规划 → 选工具 → 执行 → 作答**，并逐步补齐记忆、轨迹、反思、多 Agent 协作。

个人学习项目，不做商业产品。架构上刻意保持模块化单体（DDD 分包），每个机制都要能回答「为什么这样设计、边界在哪、替代方案是什么」。

## 当前状态

| 阶段 | 内容 | 状态 |
|---|---|---|
| V1 | Runtime / Lifecycle / Pipeline、两阶段 Tool 解析、事件总线 | 完成 |
| V1.1 | 节点模式与计划模式收敛、LLM Planner、LLM Tool 选择器 | 完成 |
| V2 · M1 | Memory：N 轮窗口 + 消息落库 + 注入提示词 | 完成 |
| V2 · M2 | Trace：轨迹落库 + 查询 API + 前端时间线 | 完成 |
| V2 · M3 | Reflection：失败后判重试 / 换工具 / 放弃 | 完成 |
| V2 · M4 | Multi-Agent：两个 Agent 串行协作 | 完成 |
| V3 | 工具循环：每轮回看工具结果、模型自判收尾（见 ADR-012） | 完成 |
| V3 · 用户体系 | 注册 / 登录（JWT）、Agent / 会话 / 轨迹按用户隔离（见 ADR-013） | 完成 |
| V3 · Redis | 令牌吊销、登录限流、会话窗口与 Agent 缓存（见 ADR-014） | 完成 |
| V3 · 单会话 | 每账号只保留最近一次登录，新登录顶掉旧令牌（见 ADR-015） | 完成 |

里程碑定义见 [docs/PRD.md](docs/PRD.md)。

## 执行链路

```
POST /api/runtime/stream
  └─ RuntimeController → DefaultAgentRuntime → DefaultRuntimeLifecycle
       └─ DefaultPipeline.execute()
            └─ 循环模式（默认，app.loop.enabled=true）
                 AgentLoopExecutor    加载历史 → [模型调用工具 → 结果回灌]* → 模型收尾作答
                                      → 落库 user / assistant

            └─ 计划模式（app.loop.enabled=false，回退对照）
                 MemoryLoadNode(0)     加载历史窗口 + 跨轮事实
                 PlannerNode(1)        LLM 一次性产出 ExecutionPlan
                 ExecutorNode(2)       逐步执行（Capability → Tool 两阶段解析）
                 ResponderNode(3)      LLM 基于步骤结果流式作答
                 MemoryPersistNode(4)  落库 user / assistant 消息
```

循环模式下**下一步做什么由模型在看到上一步结果后决定**，代码只提供工具、预算与记录；
收尾判据只有一条：模型本轮不再返回 `tool_calls`。设计细节见
[docs/design/agent-loop.md](docs/design/agent-loop.md)。

关键约束：节点之间**只通过 `AgentContext` 共享数据**，不直接互相调用；阶段状态随请求隔离，不存在单例可变状态。

## 快速启动

### 1. 准备数据库

```bash
mysql -uroot -p < backend/src/main/resources/db/schema.sql
```

`schema.sql` 不会随应用启动自动执行（脚本内含 `CREATE DATABASE`，交给手工初始化更可控）。

### 2. 启动 Redis（可选，但推荐）

令牌吊销、登录限流、会话窗口缓存都依赖 Redis：

```bash
redis-server                   # 默认 localhost:6379，无密码即可
```

连接信息可用 `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD` 覆盖。

**没有 Redis 也能跑**：应用启动时不会连 Redis，运行期读不到就回源数据库，
只在日志里打一条降级告警。此时「退出登录立即失效」「登录失败限流」不生效。
想显式关掉可设 `CACHE_ENABLED=false`。

### 3. 启动后端

```bash
cd backend
mvn spring-boot:run          # 默认 dev profile，端口 8080
```

开发环境默认连接 `localhost:3306/mini_agent`，账号 `root / 123456`，可用环境变量覆盖：
`MYSQL_URL`、`MYSQL_USERNAME`、`MYSQL_PASSWORD`。

**已有数据库需要先跑一次用户模块迁移**（`CREATE TABLE IF NOT EXISTS` 不会给旧表加列）：

```bash
mysql -uroot -p < backend/src/main/resources/db/migration-v3-user-auth.sql
```

dev 首次启动会自动创建管理员 **admin / admin123**（只在账号不存在时创建，不会重置改过的密码）。
登录后可在左下角头像旁的按钮退出，密码通过 `PUT /api/users/me/password` 修改。

JWT 密钥开发环境有默认值，生产必须显式注入，否则拒绝启动：

```bash
export AUTH_JWT_SECRET=<至少 32 字符的随机串>
```

默认**单账号单会话**：同一账号在新设备登录后，旧设备的令牌立即失效（401）。
需要手机与电脑同时在线时设置 `AUTH_SINGLE_SESSION=false`。

### 4. 配置 LLM

后端没有规则兜底，**LLM 不可用时规划会直接失败**。开发环境默认走智谱开放平台（GLM-4.7）：

```bash
export ZLP_API_KEY=<你的密钥>      # 也可用 LLM_API_KEY 覆盖
```

`app.llm` 的默认值在 `application-dev.yml`：`base-url=https://open.bigmodel.cn/api/paas/v4`、
`model=glm-4.7`、`thinking-enabled=false`。最后一项不能改成 true——glm-4.7 开思考会把
token 预算耗在 reasoning 上，返回的 content 为空。

切回本机 Ollama：

```bash
export LLM_BASE_URL=http://localhost:11434/v1
export LLM_MODEL=qwen2.5-coder:1.5b
```

生产 profile 强制要求显式给出 `LLM_BASE_URL` 与密钥，缺失会在启动时失败。

### 5. 启动前端

```bash
cd frontend
npm install
npm run dev                  # 端口 5173，/api 代理到 8080
```

首次进入会跳登录页：用 `admin / admin123` 登录，或在注册页新建账号。
新账号能看到平台内置 Agent（`owner_id` 为空），自己创建的 Agent 只有自己可见。

## 目录结构

```
backend/src/main/java/com/example/miniaagent/
├─ agent/       Agent 定义与 CRUD；AgentContext / RuntimeData / ExecutionHistory
├─ runtime/     执行链：Runtime、Lifecycle、Pipeline 与节点、SSE 入口
├─ planner/     Planner 端口、ExecutionPlan 领域模型、PlannerNode
├─ llm/         OpenAI 兼容客户端、LlmPlanner、LlmToolSelector、SSE 解析
├─ tool/        Capability / Tool 注册与选择、4 个能力域 13 个 demo 工具
├─ memory/      会话与消息持久化、窗口加载与落库节点
├─ trace/       执行轨迹落库与查询（汇总 + 步骤）
├─ reflection/  失败后判定重试 / 换工具 / 放弃
├─ orchestration/ 多 Agent 串行协作
├─ user/        账号：注册、登录校验、资料与密码修改
├─ auth/        JWT 签发校验、请求拦截器、UserContext、令牌吊销、登录限流
├─ cache/       Redis 门面、键约定、失败降级
├─ event/       领域事件总线（为可观测与后续协作预留）
└─ common/      统一响应 R、全局异常处理、CORS、MDC

frontend/src/
├─ api/         axios 封装（统一带令牌）与 SSE 流式封装
├─ stores/      Pinia：会话状态（按用户隔离）+ 登录态
├─ views/chat/  单页聊天界面
├─ views/login/ 登录 / 注册页
├─ components/  Markdown 渲染
└─ types/       与后端 DTO 对应的类型定义
```

## 文档

| 文档 | 内容 |
|---|---|
| [docs/PRD.md](docs/PRD.md) | V2 里程碑与验收标准（权威） |
| [docs/principles.md](docs/principles.md) | AP-001 ~ AP-038 架构原则 |
| [docs/adr/](docs/adr/) | 跨模块决策记录 ADR-001 ~ ADR-014 |
| [docs/design/](docs/design/) | 模块设计：agent-loop / user-auth / redis-cache / agent-context / lifecycle / execution-plan / pipeline / planner / memory / tool / trace / reflection / multi-agent |
| [docs/archive/](docs/archive/) | 历史快照，**不再维护**，与代码冲突时以代码为准 |

## 已知限制

- 工具是 demo 级 mock：`MetricFixtures` / `OpsFixtures` 硬编码 4 台机器与 1 个固定故障剧本，没有真实采集
- 排查依赖单次规划：计划读不到上一步返回值，因此没有「先看清单再决定查哪台」的自适应排查
- 测试全部是单元测试与 standalone MockMvc，**没有 `@SpringBootTest`**，也没有 MySQL 集成测试
- 轨迹只追加不清理，暂无归档策略
- 循环模式下回答是**整段推送**（非逐 token 流式），且每轮都重发工具声明，8 步排查约 2.2 万 prompt token
- 循环模式的工具参数由模型自由生成，可能把多个工具输出合并成一个对象；靠工具侧类型校验拒收兜底
- 多 Agent 只支持串行（≤5 个阶段），职责区分依赖提示词，没有 action 级权限；阶段间只传文本
- Reflection 只在步骤失败时介入（重试 / 换工具 / 放弃，整条执行最多 1 次），
  不做「结果是否充分」的成功路径评审
- 前端 Element Plus 全量引入，主包约 1 MB
- dev profile 的数据库口令与 CORS `*` 仅为本地便利，生产必须走环境变量白名单
- 单账号单会话：同一账号不能多设备同时在线（可用 `AUTH_SINGLE_SESSION=false` 关闭）；
  已建立的 SSE 连接不会被打断，正在输出的回答会跑完
- 用户体系没有令牌刷新：过期即重新登录；吊销、限流与单会话都依赖 Redis，
  Redis 不可用时自动降级（吊销与单会话失效、限流不计数）
- Redis 未开持久化时重启会丢黑名单与失败计数，已退出令牌会复活到过期
- 会话缓存 TTL 30 分钟、Agent 缓存 10 分钟：绕过应用直接改库时存在最长 TTL 的不同步窗口
- 平台内置 Agent（`owner_id` 为空）对所有登录用户可见可用，普通用户不能修改
