import axios from 'axios'
import type { Agent, ApiResponse, RuntimeExecuteRequest, RuntimeResult } from '@/types'

const instance = axios.create({
  baseURL: '/api',
  timeout: 60000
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
export const ping = () => instance.get('/system/ping')

// Agent 管理
export const listAgents = () => instance.get<ApiResponse<Agent[]>>('/agent')
export const createAgent = (agent: Partial<Agent>) =>
  instance.post<ApiResponse<Agent>>('/agent', agent)

// Runtime 执行
export const runtimeExecute = (payload: RuntimeExecuteRequest) =>
  instance.post<ApiResponse<RuntimeResult>>('/runtime/execute', payload)
