import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'Chat',
    component: () => import('@/views/chat/ChatPage.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
