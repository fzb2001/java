import type { AuthUser } from '@/types'

/**
 * 登录态本地存储
 * <p>
 * 令牌放 localStorage 而不是内存：刷新页面不该掉登录。
 * 代价是 XSS 能读到它——这也是为什么后端不把令牌放进 Cookie：
 * 一旦用 Cookie，还得额外处理 CSRF，而当前是纯前端 + Bearer。
 * <p>
 * 用户信息一并缓存只是为了「刷新后不白屏一下」，真正的口径仍以 `/api/auth/me` 为准。
 */
const TOKEN_KEY = 'mini-agent.token'
const USER_KEY = 'mini-agent.user'

/**
 * 读取令牌
 *
 * @returns 令牌；未登录时为 null
 */
export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

/**
 * 保存令牌
 *
 * @param token JWT
 */
export function setToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token)
}

/**
 * 读取缓存的用户信息
 *
 * @returns 用户；缓存损坏时返回 null
 */
export function getCachedUser(): AuthUser | null {
  const raw = localStorage.getItem(USER_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as AuthUser
  } catch {
    // 手工改坏 localStorage 不该让整个应用起不来
    localStorage.removeItem(USER_KEY)
    return null
  }
}

/**
 * 缓存用户信息
 *
 * @param user 用户
 */
export function setCachedUser(user: AuthUser): void {
  localStorage.setItem(USER_KEY, JSON.stringify(user))
}

/**
 * 清空登录态
 */
export function clearAuth(): void {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
}

/** 401 跳转前暂存提示语的键 */
const NOTICE_KEY = 'mini-agent.auth-notice'

/**
 * 暂存一条「为什么被踢」的提示，登录页读取后展示一次
 * <p>
 * 用 sessionStorage 而不是 query 参数：提示语是给人看的，
 * 放在 URL 里既难看又会被用户复制分享出去。
 *
 * @param message 提示语
 */
export function setAuthNotice(message: string): void {
  try {
    sessionStorage.setItem(NOTICE_KEY, message)
  } catch {
    // 隐私模式下 sessionStorage 可能不可写，提示语丢了不影响主流程
  }
}

/**
 * 取出并清除提示语
 *
 * @returns 提示语；没有则返回 null
 */
export function takeAuthNotice(): string | null {
  try {
    const value = sessionStorage.getItem(NOTICE_KEY)
    if (value) {
      sessionStorage.removeItem(NOTICE_KEY)
    }
    return value
  } catch {
    return null
  }
}
