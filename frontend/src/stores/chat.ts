import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import type { Agent, ChatConversation, ChatMessage } from '@/types'
import { listAgents, ping, runtimeExecute } from '@/api'
import * as chatApi from '@/api/chat'

export type ThemeMode = 'light' | 'dark' | 'system'

const THEME_KEY = 'agent.chat.theme'

function generateId(): string {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 8)
}

/** 会话标题自动生成：取首条用户输入前 20 字 */
function autoTitle(text: string): string {
  const trimmed = text.trim()
  return trimmed.length > 20 ? trimmed.slice(0, 20) + '…' : trimmed || '新对话'
}

export const useChatStore = defineStore('chat', () => {
  const conversations = ref<ChatConversation[]>([])
  const activeId = ref<string | null>(null)
  const agents = ref<Agent[]>([])
  const selectedAgentId = ref<number | null>(null)
  const theme = ref<ThemeMode>('light')
  const backendOnline = ref(false)

  const activeConversation = computed<ChatConversation | null>(() => {
    if (!activeId.value) return null
    return conversations.value.find((c) => c.id === activeId.value) || null
  })

  const messages = computed<ChatMessage[]>(() => activeConversation.value?.messages || [])

  const selectedAgent = computed<Agent | null>(() => {
    const id = selectedAgentId.value
    return agents.value.find((a) => a.id === id) || agents.value[0] || null
  })

  /** 历史会话模糊搜索（标题匹配，忽略大小写） */
  const searchQuery = ref('')
  const filteredConversations = computed(() => {
    const q = searchQuery.value.trim().toLowerCase()
    if (!q) return conversations.value
    return conversations.value.filter((c) => c.title.toLowerCase().includes(q))
  })

  async function init(): Promise<void> {
    await Promise.all([loadConversations(), loadAgents(), loadTheme(), checkBackend()])
  }

  async function loadConversations(): Promise<void> {
    conversations.value = await chatApi.listConversations()
    // 默认激活最近一次会话（若有）
    if (conversations.value.length > 0 && !activeId.value) {
      activeId.value = conversations.value[0].id
    }
  }

  async function loadAgents(): Promise<void> {
    try {
      const response = await listAgents()
      agents.value = response.data.data || []
      if (agents.value.length > 0 && !selectedAgentId.value) {
        selectedAgentId.value = agents.value[0].id
      }
    } catch {
      agents.value = []
    }
  }

  async function checkBackend(): Promise<void> {
    try {
      await ping()
      backendOnline.value = true
    } catch {
      backendOnline.value = false
    }
  }

  /** 新建空会话并设为激活 */
  function newConversation(): string {
    const id = generateId()
    const conv: ChatConversation = {
      id,
      title: '新对话',
      agentId: selectedAgentId.value || 0,
      messages: [],
      createdAt: Date.now(),
      updatedAt: Date.now()
    }
    conversations.value.unshift(conv)
    activeId.value = id
    void persistConversation(conv)
    return id
  }

  function switchConversation(id: string): void {
    activeId.value = id
  }

  async function renameConversation(id: string, title: string): Promise<void> {
    const conv = conversations.value.find((c) => c.id === id)
    if (!conv) return
    conv.title = title.trim() || conv.title
    conv.updatedAt = Date.now()
    await persistConversation(conv)
  }

  async function deleteConversation(id: string): Promise<void> {
    conversations.value = conversations.value.filter((c) => c.id !== id)
    if (activeId.value === id) {
      activeId.value = conversations.value[0]?.id ?? null
    }
    await chatApi.deleteConversation(id)
  }

  async function persistConversation(conv: ChatConversation): Promise<void> {
    await chatApi.saveConversation(conv)
  }

  /**
   * 发送消息并执行 Agent。
   * 用户消息入列 -> 调 runtimeExecute -> 更新 assistant 消息。
   */
  async function sendMessage(text: string): Promise<void> {
    const input = text.trim()
    if (!input) return
    const agentId = selectedAgentId.value
    if (!agentId) return

    // 首次发送时生成标题
    let conv = activeConversation.value
    if (!conv) {
      newConversation()
      conv = activeConversation.value
    }
    if (!conv) return

    if (conv.title === '新对话') {
      conv.title = autoTitle(input)
    }
    conv.updatedAt = Date.now()

    const userMsg: ChatMessage = {
      id: generateId(),
      role: 'user',
      content: input,
      status: 'done',
      createdAt: Date.now()
    }
    const assistantMsg: ChatMessage = {
      id: generateId(),
      role: 'assistant',
      content: '',
      status: 'pending',
      createdAt: Date.now()
    }
    conv.messages.push(userMsg, assistantMsg)
    await persistConversation(conv)

    try {
      const response = await runtimeExecute({
        agentId,
        conversationId: conv.id,
        userInput: input,
        source: 'WEB',
        userId: 'admin'
      })
      const data = response.data.data
      assistantMsg.content =
        typeof data?.data === 'string' && data.data ? data.data : ''
      assistantMsg.report = assistantMsg.content
      assistantMsg.steps = data?.plan?.steps || []
      assistantMsg.success = data?.success
      assistantMsg.errorMessage = data?.errorMessage
      assistantMsg.status = data?.success ? 'done' : 'error'
      if (!assistantMsg.content && assistantMsg.errorMessage) {
        assistantMsg.content = assistantMsg.errorMessage
      }
    } catch {
      assistantMsg.content = '执行请求失败，请确认后端已启动'
      assistantMsg.success = false
      assistantMsg.status = 'error'
    }

    conv.updatedAt = Date.now()
    await persistConversation(conv)
  }

  // ---- 主题 ----
  function applyTheme(): void {
    const root = document.documentElement
    let resolved: 'light' | 'dark'
    if (theme.value === 'system') {
      resolved = window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
    } else {
      resolved = theme.value
    }
    root.dataset.theme = resolved
    // Element Plus 深色模式
    root.classList.toggle('dark', resolved === 'dark')
  }

  async function loadTheme(): Promise<void> {
    const saved = localStorage.getItem(THEME_KEY)
    theme.value = saved === 'dark' || saved === 'system' ? saved : 'light'
    applyTheme()
  }

  function setTheme(t: ThemeMode): void {
    theme.value = t
    localStorage.setItem(THEME_KEY, t)
    applyTheme()
  }

  return {
    conversations,
    activeId,
    agents,
    selectedAgentId,
    theme,
    backendOnline,
    activeConversation,
    messages,
    selectedAgent,
    searchQuery,
    filteredConversations,
    init,
    loadAgents,
    newConversation,
    switchConversation,
    renameConversation,
    deleteConversation,
    sendMessage,
    setTheme
  }
})
