# ADR-013：用户体系用 JWT，并以归属列做数据隔离

- 状态：已采纳
- 日期：2026-11-28
- 关联：ADR-001（模块化单体）、ADR-011（文档四层）

## 背景

V2 结束时项目没有任何身份概念：`conversation.user_id` 是前端随便传的字符串，
`execution_trace` 只记 `agent_id`，任何人拿到接口地址就能读写全部数据。
要变成「多用户可用」的系统，必须先回答两个问题：

1. 身份怎么证明
2. 数据怎么隔离

## 决策

### 1. 用 JWT（HS256），不用 Session

- 前后端分离 + SSE：令牌放 `Authorization` 头能同时穿过 axios 与 fetch，不需要为流式线程单独解决会话共享
- 不引入 `spring-boot-starter-security`，只引 `spring-security-crypto` 拿 BCrypt：
  完整 starter 会接管过滤链、错误响应格式，还会生成默认账号，与现有统一错误协议冲突
- 校验放在 `HandlerInterceptor` 而不是 `Filter`：拦截器抛出的异常能进入 `@RestControllerAdvice`，
  前端拿到的仍是 `{code, msg}` 而不是容器默认的 HTML 错误页

### 2. 归属落实到列，而不是「查的时候再判断关系」

`agent.owner_id`、`conversation.user_id`、`execution_trace.user_id` 三个列，
查询侧直接按列过滤；越权一律 404。

`agent.owner_id = NULL` 定义为**平台内置**：所有人可用，仅管理员可改。
这样历史 Agent 不需要迁移，新用户也有可用示例。

### 3. 身份只能来自令牌

`RuntimeExecuteRequest` / `ChainExecuteRequest` 里的 `userId` 字段已删除。
一旦允许请求体指定发起人，归属隔离就形同虚设——任何人都能把数据写到别人名下。

## 备选方案与放弃原因

| 方案 | 放弃原因 |
|---|---|
| Session + Cookie | 跨域与 SSE 都要额外处理，还要引入 CSRF 防护；收益只是「可服务端退出」 |
| Opaque token + Redis | 可撤销，但多一个存储依赖；当前没有强制下线需求 |
| Spring Security 全家桶 | 过滤链与错误协议要重写一遍去适配，代价大于收益 |
| 用 `user_id` 做逻辑外键 + 级联 | 删用户会牵动多张表；当前阶段把级联决策交给运维更简单 |
| 越权返回 403 | 会泄露资源存在性，可被用于枚举 |

## 后果

**收益**：

- 三个执行入口（同步 / 流式 / 协作）与三个查询入口（Agent / 会话 / 轨迹）口径一致
- 身份与业务解耦：`UserContext` 只解决「是谁」，归属判断在各自的服务层

**代价**（必须如实记录）：

- 无法主动作废令牌：退出只是前端丢令牌，旧令牌过期前仍有效
- 没有刷新令牌：过期即重新登录
- 没有登录限流与失败审计
- `owner_id = NULL` 的「平台内置」语义让「所有 Agent 都有主人」不成立
- 会话本地缓存必须按用户分 key，否则浏览器层仍会串数据
