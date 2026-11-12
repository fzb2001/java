import { defineStore } from 'pinia'
import { listConversationMessages } from '@/api'

/** 一条消息：content 是这一轮的结论（用户原话或最终报告） */
export interface ChatMessage {
  /** 服务端消息 ID，仅同步过来的消息才有 */
  id?: number
  role: 'user' | 'assistant'
  content: string
  /** 助手消息占位：正在执行 */
  loading?: boolean
  /** 执行失败标记，用于样式区分 */
  failed?: boolean
  /** 本轮执行的 traceId，可用于反查轨迹（M2） */
  traceId?: string
  /** 本轮耗时（毫秒） */
  duration?: number
  /** 计划状态，如 COMPLETED / FAILED */
  planStatus?: string
  /** 消息时间，ISO-8601 字符串 */
  createTime?: string
}

export interface Conversation {
  /** 前端会话 ID（列表 key） */
  id: string
  /** 传给后端的 conversationId，首条消息时后端懒创建 */
  backendId: string
  title: string
  messages: ChatMessage[]
  /** 该会话使用的 Agent，切换会话时恢复选择 */
  agentId?: number
  createdAt: number
  updatedAt: number
}

const STORAGE_KEY = 'mini-agent-conversations'
const ACTIVE_KEY = 'mini-agent-active-id'

/** 优先生成标准 UUID（后端 conversation.id 为 VARCHAR(64)，UUID 36 位） */
function uid(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return 'web-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10)
}

function load(): Conversation[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return []
    const list = JSON.parse(raw) as Conversation[]
    if (!Array.isArray(list)) return []
    return list
      .filter((c) => c && typeof c.id === 'string' && typeof c.backendId === 'string')
      .map((c) => ({
        ...c,
        messages: Array.isArray(c.messages) ? c.messages : [],
        createdAt: c.createdAt ?? Date.now(),
        updatedAt: c.updatedAt ?? c.createdAt ?? Date.now()
      }))
      .map((c) => {
        // 清理持久化残留的 loading 标记，避免刷新后卡在加载动画
        c.messages.forEach((m) => {
          m.loading = false
        })
        return c
      })
  } catch {
    return []
  }
}

function loadActiveId(): string {
  try {
    return localStorage.getItem(ACTIVE_KEY) || ''
  } catch {
    return ''
  }
}

export const useChatStore = defineStore('chat', {
  state: () => ({
    conversations: load() as Conversation[],
    activeId: loadActiveId()
  }),

  getters: {
    active: (state): Conversation | null =>
      state.conversations.find((c) => c.id === state.activeId) || null
  },

  actions: {
    persist() {
      try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(this.conversations))
        if (this.activeId) {
          localStorage.setItem(ACTIVE_KEY, this.activeId)
        } else {
          localStorage.removeItem(ACTIVE_KEY)
        }
      } catch (e) {
        // 配额不足（QuotaExceededError）时降级为仅内存存储，避免异常中断会话流程
        console.warn('会话持久化失败，本地存储空间可能已满:', e)
      }
    },

    /**
     * 恢复上次打开的会话
     * <p>
     * 刷新后 activeId 若指向已删除的会话，则回落到列表第一条；
     * 列表为空时不创建（由调用方决定是否新建），避免每次刷新都堆积空对话。
     */
    restoreActive() {
      if (this.active) return
      const remembered = loadActiveId()
      if (remembered && this.conversations.some((c) => c.id === remembered)) {
        this.activeId = remembered
        return
      }
      if (this.conversations.length) {
        this.activeId = this.conversations[0].id
      }
    },

    /** 新建对话并切换过去，返回新会话 */
    createConversation(agentId?: number): Conversation {
      const now = Date.now()
      const conv: Conversation = {
        id: 'local-' + uid(),
        backendId: uid(),
        title: '新对话',
        messages: [],
        agentId,
        createdAt: now,
        updatedAt: now
      }
      this.conversations.unshift(conv)
      this.activeId = conv.id
      this.persist()
      return conv
    },

    select(id: string) {
      this.activeId = id
      this.persist()
    },

    ensureActive(agentId?: number): Conversation {
      if (!this.active) {
        return this.createConversation(agentId)
      }
      return this.active
    },

    addMessage(message: ChatMessage) {
      const conv = this.active
      if (!conv) return
      conv.messages.push(message)
      // 用第一条用户消息作为会话标题（服务端同样规则，保持两边一致）
      if (message.role === 'user' && (conv.title === '新对话' || !conv.title)) {
        conv.title = message.content.slice(0, 24) || '新对话'
      }
      conv.updatedAt = Date.now()
      this.persist()
    },

    /** 更新指定消息（按索引），用于把 loading 占位替换为结果 */
    patchMessage(index: number, patch: Partial<ChatMessage>) {
      const conv = this.active
      if (!conv || !conv.messages[index]) return
      Object.assign(conv.messages[index], patch)
      conv.updatedAt = Date.now()
      this.persist()
    },

    /** 更新当前会话最后一条消息 */
    updateLastMessage(patch: Partial<ChatMessage>) {
      const conv = this.active
      if (!conv || !conv.messages.length) return
      this.patchMessage(conv.messages.length - 1, patch)
    },

    /**
     * 用服务端消息覆盖本地缓存
     * <p>
     * 服务端是已完成轮次的权威来源（含 id / traceId / 时间），
     * 拉取失败或服务端为空时保留本地缓存，避免离线时清空对话。
     */
    replaceMessages(conversationId: string, messages: ChatMessage[]) {
      const conv = this.conversations.find((c) => c.id === conversationId)
      if (!conv) return
      conv.messages = messages
      const firstUser = messages.find((m) => m.role === 'user')
      if (firstUser && (!conv.title || conv.title === '新对话')) {
        conv.title = firstUser.content.slice(0, 24) || '新对话'
      }
      conv.updatedAt = Date.now()
      this.persist()
    },

    /**
     * 从服务端同步某个会话的历史消息
     *
     * @returns synced 已同步 / empty 服务端无记录 / skipped 无会话 / failed 请求失败
     */
    async syncFromServer(conversationId?: string): Promise<'synced' | 'empty' | 'skipped' | 'failed'> {
      const conv = conversationId
        ? this.conversations.find((c) => c.id === conversationId)
        : this.active
      if (!conv || !conv.backendId) return 'skipped'

      try {
        const res = await listConversationMessages(conv.backendId, 100)
        const list = res.data.data || []
        if (!list.length) return 'empty'

        const messages: ChatMessage[] = list
          .filter((m) => m.role === 'user' || m.role === 'assistant')
          .map((m) => ({
            id: m.id,
            role: m.role as 'user' | 'assistant',
            content: m.content,
            traceId: m.traceId,
            createTime: m.createTime
          }))
        this.replaceMessages(conv.id, messages)
        return 'synced'
      } catch {
        return 'failed'
      }
    },

    deleteConversation(id: string) {
      const idx = this.conversations.findIndex((c) => c.id === id)
      if (idx >= 0) {
        this.conversations.splice(idx, 1)
      }
      if (this.activeId === id) {
        this.activeId = this.conversations[0]?.id || ''
      }
      this.persist()
    }
  }
})
