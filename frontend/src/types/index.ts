/**
 * 前端类型定义
 * <p>
 * 与后端 VO / DTO 一一对应，字段命名保持后端 JSON 原样（camelCase）。
 * 修改时请对照：
 * - AgentVO / AgentCreateRequest
 * - RuntimeResult / RuntimeExecuteRequest
 * - ChatMessageVO
 */

export interface ApiResponse<T = unknown> {
  code: number
  msg: string
  data: T
}

/** 对应后端 AgentVO */
export interface Agent {
  id: number
  name: string
  description?: string
  systemPrompt?: string
  createTime?: string
  updateTime?: string
}

/** 对应后端 AgentCreateRequest / AgentUpdateRequest */
export interface AgentPayload {
  name: string
  description?: string
  systemPrompt?: string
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

/**
 * 对应后端 RuntimeResult
 * <p>
 * tokenUsage / modelName / toolCalls 已由 DefaultAgentRuntime 回填；
 * 端点不返回 usage（如 Ollama 兼容端点）时仍为 null，所以只能「有值才展示」。
 */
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
  tokenUsage?: number | null
  toolCalls?: number | null
  modelName?: string | null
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

/** 对应后端 ChatMessageVO：content 是这一轮的结论，不含推理过程 */
export interface ChatMessageVO {
  id: number
  role: 'user' | 'assistant' | 'system'
  content: string
  traceId?: string
  createTime?: string
}

// ================= SSE 流式执行事件 =================
// 与后端 RuntimeStreamController / SseStreamSink 一一对应

export interface StreamStartPayload {
  v?: number
  traceId: string
  conversationId?: string
  agentId?: number
  startTime?: number
}

export interface StreamPlanStep {
  stepId?: string
  name?: string
  action?: string
  status?: string
}

/** 计划事件刻意不带各步结果：工具数据只喂给模型，不回显到前端 */
export interface StreamPlanPayload {
  planId?: string
  name?: string
  goal?: string
  steps?: StreamPlanStep[]
}

export interface StreamStepPayload {
  stepId?: string
  name?: string
  action?: string
  status: string
  index?: number
  total?: number
  durationMs?: number
  errorMessage?: string
}

export interface StreamAnswerPayload {
  delta: string
}

export interface StreamDonePayload {
  success: boolean
  traceId?: string
  conversationId?: string
  duration?: number
  planStatus?: string | null
  /** 完整回答：漏收 answer 帧时用它兜底校正 */
  data: string
  modelName?: string | null
  tokenUsage?: number | null
  toolCalls?: number | null
  truncated?: boolean
  plan?: ExecutionPlan
}

export interface StreamErrorPayload {
  code: string
  message: string
  traceId?: string
}
