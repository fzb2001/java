import axios from 'axios'
import type {
  Agent,
  AgentPayload,
  ApiResponse,
  ChatMessageVO,
  RuntimeExecuteRequest,
  RuntimeResult
} from '@/types'

const instance = axios.create({
  baseURL: '/api',
  timeout: 20000
})

/**
 * 统一业务错误对象：把后端失败响应中的 data（如 RuntimeResult）挂到 Error 上，
 * 便于调用方在 catch 中展示计划状态等执行详情。
 */
function businessError(message: string, data?: unknown): Error {
  const error = new Error(message) as Error & { data?: unknown }
  error.data = data
  return error
}

// 统一校验业务状态码：后端 code !== 0 视为失败，直接抛错，调用方只需处理成功分支
instance.interceptors.response.use(
  (response) => {
    const body = response.data as ApiResponse | undefined
    if (body && typeof body.code === 'number' && body.code !== 0) {
      return Promise.reject(businessError(body.msg || '请求失败', body.data))
    }
    return response
  },
  (error) => {
    // HTTP 4xx/5xx 走这里：优先透出后端响应体里的业务错误信息与执行详情
    const body = error?.response?.data as ApiResponse | undefined
    return Promise.reject(businessError(body?.msg || error?.message || '请求失败', body?.data))
  }
)

// 系统
export const ping = () => instance.get<ApiResponse<string>>('/system/ping')

// Agent 管理
export const listAgents = () => instance.get<ApiResponse<Agent[]>>('/agent')
export const getAgent = (id: number) => instance.get<ApiResponse<Agent>>(`/agent/${id}`)
export const createAgent = (payload: AgentPayload) =>
  instance.post<ApiResponse<Agent>>('/agent', payload)
export const updateAgent = (id: number, payload: AgentPayload) =>
  instance.put<ApiResponse<Agent>>(`/agent/${id}`, payload)
export const deleteAgent = (id: number) => instance.delete<ApiResponse<null>>(`/agent/${id}`)

/**
 * 执行 Agent
 * <p>
 * 单独放宽超时：后端 LLM 调用（本地 Ollama）超时为 120s，
 * 沿用全局 20s 会在模型推理时被前端提前判定失败。
 */
export const runtimeExecute = (payload: RuntimeExecuteRequest) =>
  instance.post<ApiResponse<RuntimeResult>>('/runtime/execute', payload, { timeout: 180000 })

/**
 * 查询会话消息（服务端历史）
 * <p>
 * limit 默认 100（后端上限 200）；会话从未落库时返回空数组，不是 404。
 */
export const listConversationMessages = (conversationId: string, limit = 100) =>
  instance.get<ApiResponse<ChatMessageVO[]>>(
    `/conversations/${encodeURIComponent(conversationId)}/messages`,
    { params: { limit } }
  )
