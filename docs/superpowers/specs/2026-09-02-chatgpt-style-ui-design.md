# ChatGPT 风格前端改造设计文档

日期：2026-09-02
状态：已批准
分支：opencode-future

## 背景与目标

将 Mini Agent Platform 前端整体改造为 ChatGPT 风格：

- 左侧栏：顶部「新建聊天」按钮 + 历史聊天列表（支持模糊搜索）
- 中间：对话界面（消息流 + 输入框）
- 移除旧模块导航（Dashboard / Runtime / Planner / Memory / Tool / Model / Workflow / MCP / Trace / Settings）
- 历史聊天持久化：当前用 localStorage 实现，后端接口层预留，未来可无痛切换后端持久化
- 双主题：浅色 / 深色 / 跟随系统

## 需求清单

1. 整个应用聊天化，去掉旧导航，移除旧模块页面及路由
2. 左侧栏包含：新建聊天按钮、历史聊天列表（含模糊搜索）、底部 Agent 在线状态与主题切换
3. 中间对话区：顶部会话标题 + Agent 选择器（默认第一个）、消息流、底部输入框（Ctrl+Enter 发送）
4. 空状态：欢迎语 + 示例提示词 chips
5. 历史记录 localStorage 持久化，API 层预留后端接口形态
6. 双主题（浅色/深色/跟随系统）
7. 回复展示：最终报告为主，执行步骤折叠在可展开的「执行详情」中
8. 会话标题自动生成（取首条用户输入前 20 字），支持重命名与删除

## 架构设计

### 路由

- 移除全部旧路由与旧页面文件
- 路由收敛为单一聊天页 `/chat`，根路径 `/` 重定向到 `/chat`
- `Layout.vue` 重构为聊天外壳（不再有多路由导航）

### 目录结构

```
src/
  api/
    index.ts        # 保留 Agent 列表 / runtimeExecute
    chat.ts         # 新增：会话接口层（预留后端，当前 localStorage 实现）
  layout/
    Layout.vue      # 重构为 ChatGPT 风格外壳
  stores/
    chat.ts         # 新增：聊天状态管理（Pinia）
  types/
    index.ts        # 新增会话/消息类型
  views/
    chat/
      ChatView.vue  # 新增：聊天主页面（侧栏 + 对话区）
```

### 数据模型

```ts
// 消息
interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string          // 用户输入 或 最终报告文本
  report?: string          // 最终报告（assistant）
  steps?: PlanStep[]       // 执行步骤（assistant，用于折叠详情）
  success?: boolean        // 执行是否成功
  errorMessage?: string    // 失败原因
  status: 'pending' | 'done' | 'error'   // pending=正在执行
  createdAt: number
}

// 会话
interface ChatConversation {
  id: string
  title: string
  agentId: number
  messages: ChatMessage[]
  createdAt: number
  updatedAt: number
}
```

### API 层（预留后端接口，当前 localStorage）

```ts
// api/chat.ts —— 接口形态与后端一致，未来切换实现即可
listConversations(): Promise<ChatConversation[]>
getConversationMessages(id: string): Promise<ChatMessage[]>
saveConversation(conversation: ChatConversation): Promise<void>
deleteConversation(id: string): Promise<void>
```

localStorage 键名：`agent.chat.conversations`。

### 状态管理（stores/chat.ts）

State：
- `conversations: ChatConversation[]`
- `activeId: string | null`
- `agents: Agent[]`
- `selectedAgentId: number | null`
- `theme: 'light' | 'dark' | 'system'`

Actions：
- `init()`：加载会话、Agent、主题
- `newConversation()`：创建空会话并设为激活
- `sendMessage(text)`：追加用户消息 → 调 runtimeExecute → 更新 assistant 消息
- `switchConversation(id)` / `deleteConversation(id)` / `renameConversation(id, title)`
- `setTheme(t)`：写 `<html data-theme>`，跟随系统用 matchMedia
- 会话搜索：前端 filter 模糊匹配标题

### 交互细节

- 发送：点击按钮或 Ctrl+Enter；执行中 assistant 气泡显示「正在执行…」加载态
- 自动标题：首条用户输入截取前 20 字
- 执行详情：assistant 消息内折叠块，默认收起，展开显示步骤时间线 + 原始 JSON
- 删除会话：确认后移除并清空 localStorage
- 主题：`document.documentElement.dataset.theme`，CSS 变量双主题

## 视觉设计

- 浅色：侧栏 `#f9f9f9`，主区 `#ffffff`，文字 `#0d0d0d`，用户气泡主色
- 深色：侧栏/主区 `#171717` / `#212121`，文字 `#ececec`
- 输入框：圆角 12px、边框、聚焦阴影、底部分布
- 消息气泡：用户右对齐主色实底，Agent 左对齐浅灰底
- 空状态：居中欢迎语 + 示例 chips

## 非目标（本次不做）

- 不做后端对话持久化接口（仅预留前端 API 层）
- 不做流式输出（后端 runtimeExecute 为一次性请求/响应）
- 不做 Markdown 渲染（报告以纯文本/等宽展示）
