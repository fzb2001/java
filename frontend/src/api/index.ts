import axios from 'axios'
import type { Agent, ApiResponse, RuntimeExecuteRequest, RuntimeResult } from '@/types'

const instance = axios.create({
  baseURL: '/api',
  timeout: 60000
})

// 系统
export const ping = () => instance.get('/system/ping')

// Agent 管理
export const listAgents = () => instance.get<ApiResponse<Agent[]>>('/agent')
export const createAgent = (agent: Partial<Agent>) =>
  instance.post<ApiResponse<Agent>>('/agent', agent)

// Runtime 执行
export const runtimeExecute = (payload: RuntimeExecuteRequest) =>
  instance.post<ApiResponse<RuntimeResult>>('/runtime/execute', payload)
