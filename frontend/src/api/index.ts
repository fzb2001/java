import axios from 'axios'
import type { Agent, ApiResponse, LlmModelInfo, RuntimeExecuteRequest, RuntimeResult } from '@/types'

const instance = axios.create({
  baseURL: '/api',
  timeout: 60000
})

export { instance }

// 系统
export const ping = () => instance.get('/system/ping')

// 大模型
export const listLlmModels = () =>
  instance.get<ApiResponse<LlmModelInfo[]>>('/llm/models')

// Agent 管理
export const listAgents = () => instance.get<ApiResponse<Agent[]>>('/agent')
export const createAgent = (agent: Partial<Agent>) =>
  instance.post<ApiResponse<Agent>>('/agent', agent)

// Runtime 执行
export const runtimeExecute = (payload: RuntimeExecuteRequest) =>
  instance.post<ApiResponse<RuntimeResult>>('/runtime/execute', payload)

export interface StreamResult {
  ok: boolean
  text: string
  error?: string
  /** 用户主动中止（Stop） */
  aborted?: boolean
}

export interface StreamChatPayload {
  userInput: string
  systemPrompt?: string
  model?: string
  /** 会话 ID：提供时启用多轮记忆 */
  conversationId?: string
}

/**
 * 流式对话：通过 SSE 调用 /api/llm/chat/stream，实时回调模型回复片段。
 * 每个 SSE 事件为一行或多行 data:，内容片段直接拼接。
 * 传入 signal 可主动中断请求（停止生成）。
 */
export async function streamChat(
  payload: StreamChatPayload,
  onChunk?: (chunk: string) => void,
  signal?: AbortSignal
): Promise<StreamResult> {
  let response: Response
  try {
    response = await fetch('/api/llm/chat/stream', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
      signal
    })
  } catch (e) {
    if ((e as Error).name === 'AbortError') {
      return { ok: false, text: '', error: '已停止生成', aborted: true }
    }
    return { ok: false, text: '', error: (e as Error).message }
  }

  if (!response.ok || !response.body) {
    let msg = `请求失败 (${response.status})`
    try {
      const data = await response.json()
      if (data && data.msg) msg = data.msg
    } catch {
      /* 忽略解析失败 */
    }
    return { ok: false, text: '', error: msg }
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let text = ''

  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })

      // 按空行分割 SSE 事件
      let idx: number
      while ((idx = buffer.indexOf('\n\n')) >= 0) {
        const event = buffer.slice(0, idx)
        buffer = buffer.slice(idx + 2)

        // 一个事件内多行 data: 用换行拼接（对应片段含换行的情况）
        const dataLines: string[] = []
        for (const line of event.split('\n')) {
          if (line.startsWith('data:')) {
            dataLines.push(line.slice(5).trimStart())
          }
        }
        const payload = dataLines.join('\n')
        if (!payload || payload === '[DONE]') continue

        text += payload
        onChunk?.(payload)
      }
    }
    return { ok: true, text }
  } catch (e) {
    if ((e as Error).name === 'AbortError') {
      return { ok: false, text, error: '已停止生成', aborted: true }
    }
    return { ok: false, text, error: (e as Error).message }
  }
}
