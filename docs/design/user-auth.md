# 用户与认证模块设计

> 最后校对：2026-11-28 · 与代码冲突时以代码为准

## 1. 目标与边界

**要解决的三件事**：

1. 谁能进系统（登录 / 注册）
2. 进来之后能看见什么（Agent / 会话 / 轨迹按用户隔离）
3. 身份从哪来（令牌，而不是请求体里的 `userId`）

**明确不做**：

- 角色权限矩阵（只有 ADMIN / USER 两档，够用）
- 第三方登录、短信验证码、找回密码邮件
- 令牌刷新与强制下线（无状态 JWT 没有「服务端退出」）
- 登录失败次数限制（见第 8 节）

## 2. 表结构

```sql
app_user
  id / username(唯一) / password_hash / nickname / role / status
  last_login_time / create_time / update_time

agent.owner_id            NULL = 平台内置，所有人可见
conversation.user_id      会话归属（VARCHAR，与 trace 保持一致）
execution_trace.user_id   轨迹归属，查询隔离依据
```

三个归属列都是**冗余存储**，不做外键：

- 与现有 `chat_message` / `execution_trace` 的风格一致，跨表约束交给应用层
- 外键会让「删用户」变成一件需要级联决策的事，当前阶段不值得
- 查询侧只按列过滤，不 join，性能也更可控

## 3. 认证流程

### 注册

```
POST /api/auth/register {username, password, nickname?}
  → 校验格式（3-32 位字母数字下划线短横线 / 密码 6-64）
  → 归一化用户名（trim + 小写）
  → 查重（存在即 409）
  → BCrypt 哈希 → 落库（role=USER, status=1）
  → 直接签发令牌返回（不让用户再登录一次）
```

并发注册同名时，唯一索引 `uk_username` 是最终裁判，捕获 `DuplicateKeyException` 转 409，
不会漏成 500。

### 登录

```
POST /api/auth/login {username, password}
  → 按用户名查
  → BCrypt.matches（用户不存在时也做一次同成本比较，削弱时序差异）
  → 失败统一 401「用户名或密码错误」（不区分账号是否存在，防枚举）
  → status=0 → 403
  → 更新 last_login_time（失败只记日志，不影响登录结果）
  → 签发 JWT
```

### 请求鉴权

```
Authorization: Bearer <jwt>
  → AuthInterceptor（只拦 /api/**）
  → JwtService.verify：验签 + 过期 + 取出 jti
  → TokenBlacklist.isRevoked(jti)：查 Redis 吊销名单
  → SessionRegistry.isCurrent(userId, jti)：查该账号当前会话
  → UserContext.set(principal)
  → afterCompletion 无条件 clear()
```

`UserContext` 用 ThreadLocal 而不是一路传参：否则每个业务方法都要多一个 `userId` 形参。
代价是**必须清理**——Tomcat 线程会复用，不清理等于把上一个用户的身份送给下一个请求。

白名单只有三个：`/api/auth/login`、`/api/auth/register`、`/api/runtime/health`
（健康检查用于探活，鉴权会让负载均衡误判服务不可用）。

## 4. 为什么是 JWT

| 方案 | 结论 |
|---|---|
| Session + Cookie | 前后端分离 + SSE，跨域与流式线程都要额外处理；还要引入 CSRF 防护 |
| JWT + Authorization 头 | 无状态、能穿代理、SSE 用 fetch 也能带 |
| Opaque token + Redis | 可撤销，但要为每一次鉴权查存储；JWT + jti 黑名单只在退出时写一次 |
| JWT + jti 黑名单（**采用**） | 常态零存储查询，退出/强制下线时写一条带 TTL 的记录 |

JWT 的代价是「无法主动作废」，用 jti 黑名单补上：
登出时把 `jti` 写入 Redis（TTL = 令牌剩余有效期），拦截器验签后查一次。
这样既不牺牲无状态带来的横向扩展，又能做到「退出立即生效」。
Redis 不可用时退化为「只验签不查黑名单」，取舍见 [redis-cache.md](redis-cache.md) 第 5 节。

### 单账号单会话

Redis 里还存了一份「该账号当前有效的 jti」（`mm:auth:session:<userId>`）：

```
登录签发 jti=X → 覆盖写入该账号的当前 jti
请求校验      → 令牌 jti 与记录不一致 → 401「账号已在其他设备登录」
```

它和黑名单的分工：黑名单记「这张令牌主动退出」，会话记录表达「这个账号只有最近一次登录有效」。
退出时**不删除**会话记录——删了会让「读不到记录」按放行处理，更早的令牌反而复活。

取舍与并发语义见 [ADR-015](../adr/015-single-session-per-account.md)。
可以用 `app.auth.single-session-enabled=false` 关闭，退化为多设备同时在线。

## 5. 密码存储

- BCrypt，强度 10（约 60-100ms/次）
- 只用 `spring-security-crypto`，**不引 `spring-boot-starter-security`**：
  后者会带来一整套自动装配的过滤链、默认登录页与随机密码账号，与现有的
  `@RestControllerAdvice` 错误协议冲突
- 实体里没有明文字段，VO 里没有哈希字段——两层都不给泄露留通道

## 6. 归属规则

| 资源 | 可见 | 可改 |
|---|---|---|
| Agent（`owner_id = 自己`） | 自己 | 自己 |
| Agent（`owner_id = NULL`，平台内置） | 所有人 | 仅 ADMIN |
| Agent（`owner_id = 别人`） | 不可见（404） | 不可见（404） |
| 会话 / 轨迹 | 归属人；ADMIN 全部 | 只读资源 |
| 管理员 | 全部 Agent 与轨迹 | 全部 |

几条刻意的选择：

1. **越权返回 404 而不是 403**。403 等于确认「这个 ID 存在，只是不给你看」，
   可以被用来枚举资源；对调用方来说两种情况的处置没有差别。
2. **`owner_id = NULL` 表示平台内置**，不做历史数据迁移。
   好处是老 Agent 升级后不会突然消失，新注册用户一进来就有可用示例；
   代价是「所有 Agent 都属于某个人」这个更干净的口径暂时不成立。
3. **执行入口也要校验会话归属**。只在「查消息」接口校验是不够的：
   用别人的 `conversationId` 调 `/api/runtime/execute`，模型会加载那段历史，
   回答里就带出了别人的上下文。所以 `ConversationAccessGuard` 放在三个执行入口上。

## 7. 前端

- 令牌存 `localStorage`，axios 请求拦截器统一加头；SSE 用 `fetch`，必须手动加（不走 axios）
- 401 → 清空本地登录态并整页跳 `/login?redirect=...`（不用 router，避免循环依赖）
- 路由守卫只看「有没有令牌」；有令牌但没用户缓存时拉一次 `/api/auth/me`
- **会话本地缓存按用户隔离**（`mini-agent-conversations:<userId>`）：
  浏览器是共享的，共用一份 key 会让后登录的人看到前一个人的会话标题与消息
- `userId` 已从所有请求体里删除：身份只能来自令牌

## 8. 已知限制

- **令牌吊销依赖 Redis**：退出登录会把 jti 写入黑名单（TTL = 剩余有效期），
  Redis 不可用时按「未吊销」放行（见 [redis-cache.md](redis-cache.md) 第 5 节）
- **登录限流依赖 Redis**：按用户名计数，默认 5 次 / 15 分钟；Redis 不可用时不计数
- **单账号单会话**：同一账号只能在一处在线，新登录会顶掉旧令牌；
  需要多设备时设置 `app.auth.single-session-enabled=false`
- **没有刷新令牌**：令牌过期即重新登录（dev 7 天 / prod 24 小时）
- **没有操作审计**：登录成功/失败只打日志，没有落表
- **角色只有两档**：没有「按 Agent 授权给某个用户」这种细粒度共享
- 前端令牌在 localStorage，XSS 可读；这也是没有改用 Cookie 的原因之一（避免再引入 CSRF）
