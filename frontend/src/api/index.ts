import axios from 'axios'
import type {
  Agent,
  AgentPayload,
  ApiResponse,
  ChainResult,
  ChatMessageVO,
  TraceDetail
} from '@/types'
import { API_BASE } from './base'

const instance = axios.create({
  baseURL: API_BASE,
  timeout: 20000
})

/**
 * 统一业务错误对象：把后端失败响应中的 data 挂到 Error 上，
 * 便于调用方在 catch 中按需读取执行详情。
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

// Agent：页面只用「列表」与「初始化」两个能力，增删改暂无可视入口
export const listAgents = () => instance.get<ApiResponse<Agent[]>>('/agent')
export const createAgent = (payload: AgentPayload) =>
  instance.post<ApiResponse<Agent>>('/agent', payload)

/**
 * 查询会话消息（服务端历史）
 * <p>
 * 默认取 100 条；后端默认 50、上限 200。会话从未落库时返回空数组，不是 404。
 */
export const listConversationMessages = (conversationId: string, limit = 100) =>
  instance.get<ApiResponse<ChatMessageVO[]>>(
    `/conversations/${encodeURIComponent(conversationId)}/messages`,
    { params: { limit } }
  )

/**
 * 查询一次执行的完整轨迹
 * <p>
 * 不存在时后端返回 404，会被拦截器转成 Error，调用方按失败态展示即可。
 */
export const getTrace = (traceId: string) =>
  instance.get<ApiResponse<TraceDetail>>(`/traces/${encodeURIComponent(traceId)}`)

/** 串行协作请求体 */
export interface ChainExecutePayload {
  /** 参与协作的 Agent，按执行顺序；省略时后端取库中前两个 */
  agentIds?: number[]
  conversationId?: string
  userInput: string
  userId?: string
}

/**
 * 触发多 Agent 串行协作
 * <p>
 * 不传 conversationId：协作链的中间输出会被注入成下游的 userInput，
 * 写进用户会话会把这类合成提示词混进历史，因此交给后端用 chainId 兜底。
 */
export const runChain = (payload: ChainExecutePayload) =>
  instance.post<ApiResponse<ChainResult>>('/orchestration/execute', payload, { timeout: 240000 })
