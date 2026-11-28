/**
 * 前端类型定义
 * <p>
 * 与后端 VO / DTO 一一对应，字段命名保持后端 JSON 原样（camelCase）。
 * 可空性按后端实际序列化结果声明：后端用包装类型（Long / Integer / String），
 * 未赋值时序列化为 null，这里不能写成必填非空。
 */

export interface ApiResponse<T = unknown> {
  code: number
  msg: string
  data: T
}

/** 对应后端 UserVO；不含 passwordHash（后端 VO 里根本没有这个字段） */
export interface AuthUser {
  id: number
  username: string
  nickname?: string | null
  role: 'ADMIN' | 'USER'
  createTime?: string | null
  lastLoginTime?: string | null
}

/** 对应后端 LoginVO：登录与注册都返回这个结构 */
export interface LoginResult {
  token: string
  tokenType: string
  /** 过期时间（毫秒时间戳） */
  expiresAt: number
  user: AuthUser
}

/** 对应后端 LoginRequest */
export interface LoginPayload {
  username: string
  password: string
}

/** 对应后端 RegisterRequest */
export interface RegisterPayload {
  username: string
  password: string
  nickname?: string
}

/** 对应后端 AgentVO；description / systemPrompt 为 TEXT 列，可为空 */
export interface Agent {
  id: number
  name: string
  description?: string | null
  systemPrompt?: string | null
  createTime?: string | null
  updateTime?: string | null
}

/** 对应后端 AgentCreateRequest / AgentUpdateRequest */
export interface AgentPayload {
  name: string
  description?: string
  systemPrompt?: string
}

/** 对应后端 PlanStatus 枚举 */
export type PlanStatus =
  | 'CREATED'
  | 'RUNNING'
  | 'STEP_EXECUTING'
  | 'REFLECTION'
  | 'FINISHED'
  | 'FAILED'

/** 对应后端 PlanStepStatus 枚举 */
export type PlanStepStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'SKIPPED'

export interface PlanStep {
  stepId: string
  name: string
  description?: string
  action: string
  inputMapping: Record<string, string>
  outputKey?: string
  status: PlanStepStatus
  result?: unknown
  errorMessage?: string
}

export interface ExecutionPlan {
  planId: string
  name: string
  goal: string
  steps: PlanStep[]
  status: PlanStatus
  currentStep?: number
  result?: unknown
  createTime?: string
  updateTime?: string
}

/** 同步执行接口的请求体（当前前端主链路走 SSE，此类型供流式请求复用） */
export interface RuntimeExecuteRequest {
  agentId: number
  conversationId?: string
  userInput?: string
  variables?: Record<string, unknown>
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

// ================= 执行轨迹（M2 Trace）=================

/** 单步轨迹：对应后端 TraceStepVO */
export interface TraceStep {
  stepIndex: number
  stepId?: string | null
  name?: string | null
  action?: string | null
  toolName?: string | null
  selectionReason?: string | null
  selectionSource?: string | null
  /** 工具入参 JSON 字符串（后端截断 8KB） */
  inputJson?: string | null
  outputJson?: string | null
  success?: boolean | null
  errorMessage?: string | null
  durationMs?: number | null
  /** 反思结论，形如 "RETRY: 连接超时" */
  reflection?: string | null
  retryCount?: number | null
}

/** 轨迹详情：对应后端 TraceDetailVO */export interface TraceDetail {
  traceId: string
  conversationId?: string | null
  agentId?: number | null
  userInput?: string | null
  planId?: string | null
  goal?: string | null
  status?: string | null
  success?: boolean | null
  errorMessage?: string | null
  stepCount?: number | null
  durationMs?: number | null
  modelName?: string | null
  promptTokens?: number | null
  completionTokens?: number | null
  createTime?: string | null
  steps: TraceStep[]
}

// ================= 多 Agent 串行协作（M4）=================

/** 协作链中的一个阶段，对应后端 ChainResultVO.StageVO */
export interface ChainStage {
  index: number
  agentId: number
  agentName: string
  traceId: string
  success: boolean
  output?: string | null
  errorMessage?: string | null
  durationMs?: number
}

/** 一次串行协作的完整结果，对应后端 ChainResultVO */
export interface ChainResult {
  chainId: string
  success: boolean
  errorMessage?: string | null
  durationMs: number
  stages: ChainStage[]
}

// ================= SSE 流式执行事件 =================
// 与后端 RuntimeStreamController / SseStreamSink 一一对应

export interface StreamStartPayload {
  /** 协议版本，后端当前固定发 1 */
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
  status?: PlanStepStatus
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
  status: PlanStepStatus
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
  planStatus?: PlanStatus | null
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
