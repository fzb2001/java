import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/LoginPage.vue'),
    meta: { public: true }
  },
  {
    path: '/',
    name: 'Chat',
    component: () => import('@/views/chat/ChatPage.vue')
  },
  {
    // 未匹配的路径回首页，避免手误输入后看到空白页
    path: '/:pathMatch(.*)*',
    redirect: '/'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

/**
 * 全局守卫
 * <p>
 * 判断依据只有「有没有令牌」：
 * - 没有 → 去登录页，并把当前路径带上，登录后能回到原处
 * - 有但没用户信息（例如清了缓存）→ 拉一次 /auth/me
 * - 令牌过期 → /auth/me 返回 401，axios 拦截器会清空并整页跳登录
 */
router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (to.meta.public) {
    // 已登录还去登录页，直接回首页
    return auth.isLoggedIn && to.path === '/login' ? '/' : true
  }

  if (!auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (!auth.user) {
    try {
      await auth.loadMe()
    } catch {
      auth.reset()
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }

  return true
})

export default router
