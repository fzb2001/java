import type {
  RuntimeExecuteRequest,
  StreamAnswerPayload,
  StreamDonePayload,
  StreamErrorPayload,
  StreamPlanPayload,
  StreamStartPayload,
  StreamStepPayload
} from '@/types'
import { clearAuth, getToken, setAuthNotice } from '@/utils/token'
import { API_BASE } from './base'

/**
 * 流式执行的回调集合
 * <p>
 * 事件名与后端 SseStreamSink 一一对应。任何回调都不应抛异常——
 * 抛了会中断读流，前端就再也收不到 done。
 */
export interface StreamHandlers {
  onStart?: (payload: StreamStartPayload) => void
  onPlan?: (payload: StreamPlanPayload) => void
  onStep?: (payload: StreamStepPayload) => void
  onAnswer?: (delta: string) => void
  onDone?: (payload: StreamDonePayload) => void
  onError?: (payload: StreamErrorPayload) => void
}

interface SseFrame {
  event: string
  data: string
}

/** 与 axios 复用同一前缀，换域名 / 子路径时不会只坏一条链路 */
const STREAM_URL = `${API_BASE}/runtime/stream`

/**
 * 流式执行 Agent
 * <p>
 * 用 fetch + ReadableStream 而不是 EventSource：SSE 规范里 EventSource 只支持 GET，
 * 也不能带请求体，而 /stream 需要 POST JSON。
 *
 * @param payload 执行请求
 * @param handlers 事件回调
 * @param signal 中止信号（切换会话、卸载组件时用）
 */
export async function streamRuntimeExecute(
  payload: RuntimeExecuteRequest,
  handlers: StreamHandlers,
  signal?: AbortSignal
): Promise<void> {
  // fetch 不会走 axios 的拦截器，令牌必须在这里手动带上
  const token = getToken()
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream'
  }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  const response = await fetch(STREAM_URL, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
    signal
  })

  if (!response.ok || !response.body) {
    if (response.status === 401) {
      clearAuth()
      setAuthNotice('登录已过期，请重新登录')
      const redirect = encodeURIComponent(window.location.pathname + window.location.search)
      window.location.replace(`/login?redirect=${redirect}`)
    }
    throw await buildHttpError(response)
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let settled = false

  const dispatch = (raw: string) => {
    if (settled) return
    const frame = parseFrame(raw)
    if (!frame) return

    let body: unknown
    try {
      body = JSON.parse(frame.data)
    } catch {
      console.warn('[stream] 无法解析的事件体:', frame)
      return
    }

    switch (frame.event) {
      case 'start':
        handlers.onStart?.(body as StreamStartPayload)
        break
      case 'plan':
        handlers.onPlan?.(body as StreamPlanPayload)
        break
      case 'step':
        handlers.onStep?.(body as StreamStepPayload)
        break
      case 'answer':
        handlers.onAnswer?.((body as StreamAnswerPayload).delta ?? '')
        break
      case 'done':
        settled = true
        handlers.onDone?.(body as StreamDonePayload)
        break
      case 'error':
        settled = true
        handlers.onError?.(body as StreamErrorPayload)
        break
      default:
        break
    }
  }

  try {
    for (;;) {
      const { value, done } = await reader.read()
      if (done) break
      // 统一换行：帧分隔在规范里是空行，某些代理会写成 CRLF
      buffer = (buffer + decoder.decode(value, { stream: true })).replace(/\r\n/g, '\n')
      let boundary = buffer.indexOf('\n\n')
      while (boundary >= 0) {
        const raw = buffer.slice(0, boundary)
        buffer = buffer.slice(boundary + 2)
        dispatch(raw)
        boundary = buffer.indexOf('\n\n')
      }
    }
    if (buffer.trim()) {
      dispatch(buffer)
    }
  } catch (e) {
    // 主动 abort 不是错误：切会话 / 关页面都会走到这里
    if (isAbort(e)) return
    throw e
  }

  if (!settled) {
    // 连接断了却没收到 done / error：当成中断，避免 UI 永远停在"生成中"
    handlers.onError?.({
      code: 'STREAM_INTERRUPTED',
      message: '连接意外结束，回答可能不完整'
    })
  }
}

/** 解析单个 SSE 帧：只关心 event 与 data，注释行（心跳）忽略 */
function parseFrame(raw: string): SseFrame | null {
  let event = 'message'
  const dataLines: string[] = []

  for (const line of raw.split('\n')) {
    if (!line || line.startsWith(':')) continue
    if (line.startsWith('event:')) {
      event = line.slice('event:'.length).trim()
    } else if (line.startsWith('data:')) {
      // 规范允许 "data:" 后带一个空格，也可能不带
      dataLines.push(line.slice('data:'.length).replace(/^ /, ''))
    }
  }

  if (!dataLines.length) return null
  return { event, data: dataLines.join('\n') }
}

/** 后端在进流之前失败（如 404 / 参数校验）会返回普通 JSON，转成带 data 的 Error */
async function buildHttpError(response: Response): Promise<Error> {
  let text = ''
  try {
    text = await response.text()
  } catch {
    // 读不到就别管，用状态码兜底
  }

  let parsed: { msg?: string; data?: unknown } | null = null
  try {
    parsed = JSON.parse(text)
  } catch {
    // 非 JSON（例如网关 HTML 错误页），忽略
  }

  const error = new Error(parsed?.msg || `请求失败（HTTP ${response.status}）`)
  ;(error as Error & { data?: unknown }).data = parsed?.data
  return error
}

function isAbort(error: unknown): boolean {
  return error instanceof Error && error.name === 'AbortError'
}
