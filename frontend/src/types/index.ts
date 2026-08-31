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
