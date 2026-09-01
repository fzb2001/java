import { defineStore } from 'pinia'

export interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  loading?: boolean
  meta?: string
}

export interface Conversation {
  /** 前端会话 ID */
  id: string
  /** 传给后端的 conversationId */
  backendId: string
  title: string
  messages: ChatMessage[]
  createdAt: number
}

const STORAGE_KEY = 'mini-agent-conversations'

function genId(prefix: string): string {
  return prefix + '-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8)
}

function load(): Conversation[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return []
    const list: Conversation[] = JSON.parse(raw)
    // 清理：去掉持久化时残留的 loading 标记，避免刷新后卡在加载动画
    list.forEach((c) => c.messages.forEach((m) => (m.loading = false)))
    return list
  } catch {
    return []
  }
}

export const useChatStore = defineStore('chat', {
  state: () => ({
    conversations: load() as Conversation[],
    activeId: '' as string
  }),

  getters: {
    active: (state): Conversation | null =>
      state.conversations.find((c) => c.id === state.activeId) || null
  },

  actions: {
    persist() {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(this.conversations))
    },

    /** 新建对话并切换过去，返回新会话 */
    createConversation(): Conversation {
      const conv: Conversation = {
        id: genId('conv'),
        backendId: genId('web'),
        title: '新对话',
        messages: [],
        createdAt: Date.now()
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

    ensureActive(): Conversation {
      if (!this.active) {
        return this.createConversation()
      }
      return this.active
    },

    addMessage(message: ChatMessage) {
      const conv = this.active
      if (!conv) return
      conv.messages.push(message)
      // 用第一条用户消息作为会话标题
      if (message.role === 'user' && (conv.title === '新对话' || !conv.title)) {
        conv.title = message.content.slice(0, 24) || '新对话'
      }
      this.persist()
    },

    /** 更新当前会话最后一条消息（用于把 loading 消息替换为结果） */
    updateLastMessage(patch: Partial<ChatMessage>) {
      const conv = this.active
      if (!conv || !conv.messages.length) return
      Object.assign(conv.messages[conv.messages.length - 1], patch)
      this.persist()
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
