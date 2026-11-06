export interface ApiResponse<T = unknown> {
  code: number
  msg: string
  data: T
}

export interface Agent {
  id: number
  name: string
  description?: string
  systemPrompt?: string
  createTime?: string
  updateTime?: string
}

export interface PlanStep {
  stepId: string
  name: string
  description?: string
  action: string
  inputMapping: Record<string, string>
  outputKey?: string
  status: string
  result?: unknown
  errorMessage?: string
}

export interface ExecutionPlan {
  planId: string
  name: string
  goal: string
  steps: PlanStep[]
  status: string
  currentStep?: number
  result?: unknown
  createTime?: string
  updateTime?: string
}

export interface RuntimeResult {
  success: boolean
  message: string
  startTime: number
  endTime: number
  duration: number
  agentId: number
  conversationId: string
  data?: unknown
  errorMessage?: string
  traceId?: string
  plan?: ExecutionPlan
}

export interface RuntimeExecuteRequest {
  agentId: number
  conversationId?: string
  userInput?: string
  variables?: Record<string, unknown>
  userId?: string
  source?: string
}

/** 聊天消息 */
export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  /** 用户输入或最终报告文本 */
  content: string
  /** 最终报告（assistant） */
  report?: string
  /** 执行步骤（assistant，用于折叠详情） */
  steps?: PlanStep[]
  /** 执行是否成功 */
  success?: boolean
  /** 失败原因 */
  errorMessage?: string
  /** pending=正在执行 done=完成 error=失败 */
  status: 'pending' | 'done' | 'error'
  /** 用户主动停止生成 */
  stopped?: boolean
  createdAt: number
}

/** 聊天会话（摘要，不含消息；消息单独查询） */
export interface ChatConversation {
  id: string
  title: string
  createdAt: number
  updatedAt: number
}

/** 会话按时间分组（侧栏展示） */
export interface ConversationGroup {
  label: string
  items: ChatConversation[]
}

/** 后端 conversation 表记录 */
export interface ConversationRecord {
  id: number
  conversationId: string
  userId?: number | null
  agentId?: number | null
  title?: string | null
  createdAt: string
  updatedAt: string
}

/** 后端 message 表记录 */
export interface MessageRecord {
  id: number
  conversationId: string
  role: string
  content: string
  createdAt: string
}

/** 大模型信息（后端 mini-agent.llm.models 中的可用模型） */
export interface LlmModelInfo {
  name: string
  label: string
  model: string
}

/** 空状态的推荐卡片 */
export interface SuggestionItem {
  title: string
  sub: string
  prompt: string
}
