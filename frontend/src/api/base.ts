/**
 * 后端 API 前缀
 * <p>
 * axios 与 SSE 共用同一个常量：以前 stream.ts 里硬编码了 '/api/runtime/stream'，
 * 一旦 baseURL 改成独立域名或子路径，普通接口正常、流式接口静默失效。
 */
export const API_BASE = '/api'
