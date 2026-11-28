import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { fetchMe, login as apiLogin, logout as apiLogout, register as apiRegister } from '@/api'
import { clearAuth, getCachedUser, getToken, setCachedUser, setToken } from '@/utils/token'
import type { AuthUser, LoginPayload, LoginResult, RegisterPayload } from '@/types'

/**
 * 登录态
 * <p>
 * 令牌与用户缓存都在 localStorage（刷新不掉登录），
 * 但「我是谁、我是什么角色」最终以 {@link loadMe} 拉到的后端数据为准——
 * 本地缓存只用于首屏不闪，不能作为权限判断依据。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(getToken())
  const user = ref<AuthUser | null>(getCachedUser())
  const loading = ref(false)

  const isLoggedIn = computed(() => Boolean(token.value))
  const isAdmin = computed(() => user.value?.role === 'ADMIN')
  const displayName = computed(() => user.value?.nickname || user.value?.username || '')

  /** 展示用首字母：中文取第一个字，英文取首字母大写 */
  const initial = computed(() => {
    const name = displayName.value
    return name ? name.slice(0, 1).toUpperCase() : '?'
  })

  function apply(result: LoginResult): void {
    token.value = result.token
    user.value = result.user
    setToken(result.token)
    setCachedUser(result.user)
  }

  async function login(payload: LoginPayload): Promise<void> {
    const response = await apiLogin(payload)
    apply(response.data.data)
  }

  async function register(payload: RegisterPayload): Promise<void> {
    const response = await apiRegister(payload)
    apply(response.data.data)
  }

  /**
   * 拉取当前用户
   * <p>
   * 路由守卫在「有令牌但没有用户缓存」时调用；也会在资料修改后刷新。
   */
  async function loadMe(): Promise<AuthUser> {
    loading.value = true
    try {
      const response = await fetchMe()
      user.value = response.data.data
      setCachedUser(response.data.data)
      return response.data.data
    } finally {
      loading.value = false
    }
  }

  /**
   * 退出登录
   * <p>
   * 先清本地再调接口：即使后端不可达，用户也应当能退出。
   */
  async function logout(): Promise<void> {
    try {
      await apiLogout()
    } catch {
      // JWT 无状态，服务端调用失败不影响本地退出
    } finally {
      token.value = null
      user.value = null
      clearAuth()
    }
  }

  /** 本地清理，用于令牌失效（401）后的兜底 */
  function reset(): void {
    token.value = null
    user.value = null
    clearAuth()
  }

  return {
    token,
    user,
    loading,
    isLoggedIn,
    isAdmin,
    displayName,
    initial,
    login,
    register,
    loadMe,
    logout,
    reset
  }
})
