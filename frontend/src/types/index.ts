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
 * tokenUsage / modelName / toolCalls 已在后端预留，但当前尚无写入方，
 * 实际返回为 null，前端仅在非空时展示。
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
