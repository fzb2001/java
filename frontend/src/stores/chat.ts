import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import type {
  Agent,
  ChatConversation,
  ChatMessage,
  ConversationGroup,
  ConversationRecord,
  LlmModelInfo,
  MessageRecord
} from '@/types'
import { listAgents, listLlmModels, ping, streamChat } from '@/api'
import * as chatApi from '@/api/chat'

export type ThemeMode = 'light' | 'dark' | 'system'

const THEME_KEY = 'agent.chat.theme'
const DAY_MS = 24 * 60 * 60 * 1000

/** 未选择 Agent 时的默认系统提示词 */
const DEFAULT_SYSTEM_PROMPT = '你是一个智能助手，请用中文简洁、准确地回答用户的问题。'

function generateId(): string {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 8)
}

/** 会话标题自动生成：取首条用户输入前 20 字（仅本地预览，后端落库时也自动生成标题） */
function autoTitle(text: string): string {
  const trimmed = text.trim()
  return trimmed.length > 20 ? trimmed.slice(0, 20) + '…' : trimmed || '新对话'
}

/** 后端 conversation 记录 → 前端会话摘要 */
function toConversation(r: ConversationRecord): ChatConversation {
  return {
    id: r.conversationId,
    title: r.title || '新对话',
    createdAt: new Date(r.createdAt).getTime(),
    updatedAt: new Date(r.updatedAt).getTime()
  }
}

/** 后端 message 记录 → 前端消息 */
function toMessage(r: MessageRecord): ChatMessage {
  return {
    id: r.id ? String(r.id) : generateId(),
    role: r.role === 'assistant' ? 'assistant' : 'user',
    content: r.content,
    status: 'done',
    createdAt: new Date(r.createdAt).getTime()
  }
}

export const useChatStore = defineStore('chat', () => {
  const conversations = ref<ChatConversation[]>([])
  const activeId = ref<string | null>(null)
  /** 当前会话的消息（来自后端数据库） */
  const messages = ref<ChatMessage[]>([])
  const agents = ref<Agent[]>([])
  const selectedAgentId = ref<number | null>(null)
  const llmModels = ref<LlmModelInfo[]>([])
  const selectedModel = ref<LlmModelInfo | null>(null)
  const theme = ref<ThemeMode>('system')
  /** 实际生效的主题（system 解析后的结果） */
  const resolvedTheme = ref<'light' | 'dark'>('light')
  const backendOnline = ref(false)
  /** 是否正在流式接收回复 */
  const isStreaming = ref(false)

  let abortController: AbortController | null = null
  let systemThemeMq: MediaQueryList | null = null

  const activeConversation = computed<ChatConversation | null>(() => {
    if (!activeId.value) return null
    return conversations.value.find((c) => c.id === activeId.value) || null
  })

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

  /** 侧栏按「今天 / 昨天 / 前 7 天 / 更早」分组 */
  const conversationGroups = computed<ConversationGroup[]>(() => {
    const now = new Date()
    const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
    const yesterdayStart = todayStart - DAY_MS
    const weekStart = todayStart - 6 * DAY_MS

    const buckets: ConversationGroup[] = [
      { label: '今天', items: [] },
      { label: '昨天', items: [] },
      { label: '前 7 天', items: [] },
      { label: '更早', items: [] }
    ]

    for (const conv of filteredConversations.value) {
      if (conv.updatedAt >= todayStart) buckets[0].items.push(conv)
      else if (conv.updatedAt >= yesterdayStart) buckets[1].items.push(conv)
      else if (conv.updatedAt >= weekStart) buckets[2].items.push(conv)
      else buckets[3].items.push(conv)
    }

    return buckets.filter((b) => b.items.length > 0)
  })

  async function init(): Promise<void> {
    await Promise.all([loadConversations(), loadAgents(), loadLlmModels(), loadTheme(), checkBackend()])
  }

  async function loadLlmModels(): Promise<void> {
    try {
      const response = await listLlmModels()
      llmModels.value = response.data.data || []
      if (llmModels.value.length > 0 && !selectedModel.value) {
        selectedModel.value = llmModels.value[0]
      }
    } catch {
      llmModels.value = []
    }
  }

  /** 从后端加载会话列表；若当前无激活会话则激活最近一个并加载其消息 */
  async function loadConversations(): Promise<void> {
    try {
      const response = await chatApi.listConversations()
      conversations.value = (response.data.data || []).map(toConversation)
      if (conversations.value.length > 0 && !activeId.value) {
        activeId.value = conversations.value[0].id
        await loadMessages(activeId.value)
      } else if (conversations.value.length === 0) {
        activeId.value = null
        messages.value = []
      }
    } catch {
      conversations.value = []
    }
  }

  /** 加载指定会话的消息 */
  async function loadMessages(id: string): Promise<void> {
    try {
      const response = await chatApi.getConversationMessages(id)
      messages.value = (response.data.data || []).map(toMessage)
    } catch {
      messages.value = []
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

  /** 当 Agent / 模型列表为空时，重新加载（用于后端晚于前端启动的场景） */
  async function refreshIfNeeded(): Promise<void> {
    if (agents.value.length === 0 || llmModels.value.length === 0) {
      await Promise.all([loadAgents(), loadLlmModels(), checkBackend()])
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

  /** 新建空会话并设为激活（本地占位，首次发送消息后由后端落库） */
  function newConversation(): string {
    const id = generateId()
    const conv: ChatConversation = {
      id,
      title: '新对话',
      createdAt: Date.now(),
      updatedAt: Date.now()
    }
    conversations.value.unshift(conv)
    activeId.value = id
    messages.value = []
    return id
  }

  async function switchConversation(id: string): Promise<void> {
    if (isStreaming.value) stopStreaming()
    activeId.value = id
    await loadMessages(id)
  }

  async function renameConversation(id: string, title: string): Promise<void> {
    const conv = conversations.value.find((c) => c.id === id)
    const trimmed = title.trim()
    if (!conv || !trimmed) return
    try {
      await chatApi.renameConversation(id, trimmed)
      conv.title = trimmed
    } catch {
      /* 重命名失败忽略 */
    }
  }

  async function deleteConversation(id: string): Promise<void> {
    conversations.value = conversations.value.filter((c) => c.id !== id)
    if (activeId.value === id) {
      activeId.value = conversations.value[0]?.id ?? null
      if (activeId.value) {
        await loadMessages(activeId.value)
      } else {
        messages.value = []
      }
    }
    await chatApi.deleteConversation(id)
  }

  /**
   * 发送消息并执行（流式输出）。
   * 用户消息入列 -> SSE 流式接收模型回复 -> 逐段更新 assistant 消息。
   * 消息由后端持久化到 MySQL，发送完成后刷新会话列表。
   * 注意：消息对象 push 进响应式数组后，后续更新必须通过响应式代理（liveMsg）修改，
   * 直接改原始对象不会触发 Vue 重新渲染（会卡在"正在执行"）。
   */
  async function sendMessage(text: string): Promise<void> {
    const input = text.trim()
    if (!input || isStreaming.value) return
    if (!selectedModel.value) return
    const agent = selectedAgent.value
    const systemPrompt = agent?.systemPrompt || DEFAULT_SYSTEM_PROMPT

    // 首次发送时创建会话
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
    messages.value.push(userMsg, assistantMsg)
    // 响应式代理引用：后续更新一律通过它，确保 UI 实时刷新
    const assistantIndex = messages.value.length - 1
    const liveMsg = messages.value[assistantIndex]

    isStreaming.value = true
    abortController = new AbortController()

    try {
      const result = await streamChat(
        {
          userInput: input,
          systemPrompt,
          model: selectedModel.value?.name,
          conversationId: conv.id
        },
        (chunk) => {
          liveMsg.content += chunk
        },
        abortController.signal
      )

      if (result.aborted) {
        if (!liveMsg.content) {
          // 还没输出任何内容就停止：直接移除这条空的助手消息
          messages.value.splice(assistantIndex, 1)
        } else {
          liveMsg.report = liveMsg.content
          liveMsg.success = true
          liveMsg.status = 'done'
          liveMsg.stopped = true
        }
      } else if (result.ok) {
        liveMsg.success = true
        liveMsg.report = liveMsg.content
        liveMsg.status = 'done'
      } else {
        liveMsg.success = false
        liveMsg.status = 'error'
        liveMsg.errorMessage = result.error
        if (!liveMsg.content) {
          liveMsg.content = result.error || '执行失败'
        }
      }
    } catch {
      liveMsg.content = '执行请求失败，请确认后端已启动'
      liveMsg.success = false
      liveMsg.status = 'error'
    } finally {
      isStreaming.value = false
      abortController = null
    }

    // 刷新会话列表（标题/时间已由后端持久化）
    await loadConversations()
    // 若流式期间用户已切到别的会话，不要把它拉回来
    if (!activeId.value || activeId.value === conv.id) {
      activeId.value = conv.id
    }
  }

  /** 停止当前的流式生成 */
  function stopStreaming(): void {
    abortController?.abort()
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
    root.style.backgroundColor = resolved === 'dark' ? '#212121' : '#ffffff'
    resolvedTheme.value = resolved
    // Element Plus 深色模式
    root.classList.toggle('dark', resolved === 'dark')
  }

  function handleSystemThemeChange(): void {
    if (theme.value === 'system') applyTheme()
  }

  async function loadTheme(): Promise<void> {
    const saved = localStorage.getItem(THEME_KEY)
    theme.value = saved === 'dark' || saved === 'light' || saved === 'system' ? saved : 'system'
    applyTheme()
    if (!systemThemeMq && typeof window !== 'undefined' && window.matchMedia) {
      systemThemeMq = window.matchMedia('(prefers-color-scheme: dark)')
      systemThemeMq.addEventListener('change', handleSystemThemeChange)
    }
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
    llmModels,
    selectedModel,
    theme,
    resolvedTheme,
    backendOnline,
    isStreaming,
    activeConversation,
    messages,
    selectedAgent,
    searchQuery,
    filteredConversations,
    conversationGroups,
    init,
    loadAgents,
    loadLlmModels,
    loadConversations,
    loadMessages,
    refreshIfNeeded,
    newConversation,
    switchConversation,
    renameConversation,
    deleteConversation,
    sendMessage,
    stopStreaming,
    setTheme
  }
})
