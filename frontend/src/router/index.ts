import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  {
    path: '/',
    name: 'Layout',
    component: () => import('@/layout/Layout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/Dashboard.vue')
      },
      {
        path: 'runtime',
        name: 'Runtime',
        component: () => import('@/views/runtime/RuntimeConsole.vue')
      },
      {
        path: 'planner',
        name: 'Planner',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'memory',
        name: 'Memory',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'tool',
        name: 'Tool',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'model',
        name: 'Model',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'workflow',
        name: 'Workflow',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'mcp',
        name: 'MCP',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'trace',
        name: 'Trace',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      },
      {
        path: 'settings',
        name: 'Settings',
        component: () => import('@/views/coming-soon/ComingSoon.vue')
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router