import axios from 'axios'
import type {
  Agent,
  AgentPayload,
  ApiResponse,
  AuthUser,
  ChainResult,
  ChatMessageVO,
  LoginPayload,
  LoginResult,
  RegisterPayload,
  TraceDetail
} from '@/types'
import { clearAuth, getToken, setAuthNotice } from '@/utils/token'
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

/**
 * 登录失效处理
 * <p>
 * 不能直接用 router（router → store → api 会成环），所以走整页跳转。
 * 登录页本身也会返回 401（密码错误），必须排除，否则会陷入刷新循环。
 *
 * @param message 后端给的失效原因（如「账号已在其他设备登录」），登录页会展示一次
 */
function handleUnauthorized(message?: string): void {
  clearAuth()
  if (window.location.pathname.startsWith('/login')) return
  if (message) {
    setAuthNotice(message)
  }
  const redirect = encodeURIComponent(window.location.pathname + window.location.search)
  window.location.replace(`/login?redirect=${redirect}`)
}

// 每个请求自动带上令牌：业务代码不需要知道鉴权头的存在
instance.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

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
    const body = error?.response?.data as ApiResponse | undefined
    if (error?.response?.status === 401) {
      // 带上后端的原因：被新登录顶掉时提示「账号已在其他设备登录」，而不是静默跳转
      handleUnauthorized(body?.msg)
    }
    // HTTP 4xx/5xx 走这里：优先透出后端响应体里的业务错误信息与执行详情
    return Promise.reject(businessError(body?.msg || error?.message || '请求失败', body?.data))
  }
)

// ==================== 认证 ====================

/** 登录 */
export const login = (payload: LoginPayload) =>
  instance.post<ApiResponse<LoginResult>>('/auth/login', payload)

/** 注册（成功后直接返回令牌，不需要再登录一次） */
export const register = (payload: RegisterPayload) =>
  instance.post<ApiResponse<LoginResult>>('/auth/register', payload)

/** 当前登录用户：以数据库为准，而不是令牌里的快照 */
export const fetchMe = () => instance.get<ApiResponse<AuthUser>>('/auth/me')

/** 退出登录（JWT 无状态，服务端不吊销，前端丢弃令牌即可） */
export const logout = () => instance.post<ApiResponse<void>>('/auth/logout')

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
  /** 参与协作的 Agent，按执行顺序；省略时后端取当前用户可见的前两个 */
  agentIds?: number[]
  conversationId?: string
  userInput: string
}

/**
 * 触发多 Agent 串行协作
 * <p>
 * 不传 conversationId：协作链的中间输出会被注入成下游的 userInput，
 * 写进用户会话会把这类合成提示词混进历史，因此交给后端用 chainId 兜底。
 */
export const runChain = (payload: ChainExecutePayload) =>
  instance.post<ApiResponse<ChainResult>>('/orchestration/execute', payload, { timeout: 240000 })
