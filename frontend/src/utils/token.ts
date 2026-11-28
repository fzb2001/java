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
