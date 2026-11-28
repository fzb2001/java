import { defineStore } from 'pinia'
import { listConversationMessages } from '@/api'

/** 一条消息：content 是这一轮的回答（用户原话，或模型流式输出的 markdown） */
export interface ChatMessage {
  /** 服务端消息 ID，仅同步过来的消息才有 */
  id?: number
  role: 'user' | 'assistant'
  content: string
  /** 助手消息占位：正在执行 */
  loading?: boolean
  /** 正在流式接收回答（内容会持续追加） */
  streaming?: boolean
  /** 执行失败标记，用于样式区分 */
  failed?: boolean
  /** 回答被中断（客户端断开、超时、token 用尽） */
  truncated?: boolean
  /** 执行进度文案，如「正在执行 2/3 步」 */
  stepText?: string
  /** 本轮执行的 traceId，可用于反查轨迹（M2） */
  traceId?: string
  /** 本轮耗时（毫秒） */
  duration?: number
  /** 计划状态，如 FINISHED / FAILED */
  planStatus?: string
  /** 本轮 token 用量；端点不返回 usage 时为空 */
  tokenUsage?: number | null
  /** 本轮使用的模型名 */
  modelName?: string | null
  /** 本轮成功执行的工具次数 */
  toolCalls?: number | null
  /** 多 Agent 协作时的阶段标签，如「阶段 1 · 指标查询Agent」 */
  agentLabel?: string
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

/**
 * 会话本地缓存的 key
 * <p>
 * 必须按用户隔离：浏览器是共享的，如果所有账号共用一份 key，
 * 后登录的人会在侧边栏看到前一个人的会话标题与消息。
 * 后端虽然会拦住跨用户读取，但本地缓存这一层不隔离就等于没隔离。
 */
const STORAGE_PREFIX = 'mini-agent-conversations'
const ACTIVE_PREFIX = 'mini-agent-active-id'

function conversationKey(owner: string): string {
  return `${STORAGE_PREFIX}:${owner}`
}

function activeKey(owner: string): string {
  return `${ACTIVE_PREFIX}:${owner}`
}

/**
 * 流式期间的持久化节流句柄
 * <p>
 * 每个增量都全量 JSON.stringify 会把主线程卡住（报告动辄几百字 × 每秒十几次），
 * 所以攒 300ms 写一次；最后一次由 done/error 里的即时 persist 兜底。
 */
let persistTimer: ReturnType<typeof setTimeout> | null = null

/** 优先生成标准 UUID（后端 conversation.id 为 VARCHAR(64)，UUID 36 位） */
function uid(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return 'web-' + Date.now() + '-' + Math.random().toString(36).slice(2, 10)
}

/**
 * 会话标题
 * <p>
 * 与服务端 MemoryServiceImpl 同一规则：先 trim、把连续空白压成一个空格，再截 30 字。
 * 长度必须与 app.memory.title-max-length 一致，否则侧边栏标题与落库值永远不同。
 */
const TITLE_MAX_LENGTH = 30

function toTitle(content: string): string {
  const normalized = content.trim().replace(/\s+/g, ' ')
  return normalized.slice(0, TITLE_MAX_LENGTH) || '新对话'
}

function load(owner: string): Conversation[] {
  if (!owner) return []
  try {
    const raw = localStorage.getItem(conversationKey(owner))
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

function loadActiveId(owner: string): string {
  if (!owner) return ''
  try {
    return localStorage.getItem(activeKey(owner)) || ''
  } catch {
    return ''
  }
}

export const useChatStore = defineStore('chat', {
  state: () => ({
    /** 当前会话缓存归属的用户 ID；空串表示尚未绑定（未登录） */
    ownerKey: '',
    conversations: [] as Conversation[],
    activeId: ''
  }),

  getters: {
    active: (state): Conversation | null =>
      state.conversations.find((c) => c.id === state.activeId) || null
  },

  actions: {
    /**
     * 绑定当前登录用户并加载他/她的会话
     * <p>
     * 每次进入聊天页调用一次；用户没变时是空操作，不会覆盖正在进行的流式状态。
     */
    bindUser(owner: string) {
      if (this.ownerKey === owner) return
      this.ownerKey = owner
      this.conversations = load(owner)
      this.activeId = loadActiveId(owner)
    },

    persist() {
      // 未绑定用户时不落盘：宁可丢缓存，也不能把内容写进一个公共 key
      if (!this.ownerKey) return
      try {
        localStorage.setItem(conversationKey(this.ownerKey), JSON.stringify(this.conversations))
        if (this.activeId) {
          localStorage.setItem(activeKey(this.ownerKey), this.activeId)
        } else {
          localStorage.removeItem(activeKey(this.ownerKey))
        }
      } catch (e) {
        // 配额不足（QuotaExceededError）时降级为仅内存存储，避免异常中断会话流程
        console.warn('会话持久化失败，本地存储空间可能已满:', e)
      }
    },

    /** 在流式期间使用：合并多次写入成一次 localStorage 落盘 */
    persistSoon() {
      if (persistTimer) clearTimeout(persistTimer)
      persistTimer = setTimeout(() => {
        persistTimer = null
        this.persist()
      }, 300)
    },

    /**
     * 恢复上次打开的会话
     * <p>
     * 刷新后 activeId 若指向已删除的会话，则回落到列表第一条；
     * 列表为空时不创建（由调用方决定是否新建），避免每次刷新都堆积空对话。
     */
    restoreActive() {
      if (this.active) return
      const remembered = loadActiveId(this.ownerKey)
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
      // 用第一条用户消息作为会话标题（规则与服务端一致）
      if (message.role === 'user' && (conv.title === '新对话' || !conv.title)) {
        conv.title = toTitle(message.content)
      }
      conv.updatedAt = Date.now()
      this.persist()
    },

    /**
     * 向指定会话直接追加一条消息
     * <p>
     * 与 addMessage 的区别：显式带会话 ID。协作链要跑十几秒，
     * 期间用户可能切走，结果必须落到发起时的那个会话里。
     */
    appendMessageIn(conversationId: string, message: ChatMessage) {
      const conv = this.conversations.find((c) => c.id === conversationId)
      if (!conv) return
      conv.messages.push(message)
      conv.updatedAt = Date.now()
      this.persist()
    },

    /** 按会话 ID 更新指定消息
     * <p>
     * 与 patchMessage 的区别：显式带会话 ID。流式回答要跑十几秒，
     * 期间用户完全可能切到别的会话——按 activeId 写会把结果落到错误的会话里。
     */
    patchMessageIn(conversationId: string, index: number, patch: Partial<ChatMessage>) {
      const conv = this.conversations.find((c) => c.id === conversationId)
      if (!conv || !conv.messages[index]) return
      Object.assign(conv.messages[index], patch)
      conv.updatedAt = Date.now()
      this.persistSoon()
    },

    /** 向指定消息追加增量文本（流式回答专用） */
    appendMessageContent(conversationId: string, index: number, delta: string) {
      if (!delta) return
      const conv = this.conversations.find((c) => c.id === conversationId)
      const message = conv?.messages[index]
      if (!conv || !message) return
      message.content += delta
      conv.updatedAt = Date.now()
      this.persistSoon()
    },

    /** 更新指定消息（按索引），用于把 loading 占位替换为结果 */
    patchMessage(index: number, patch: Partial<ChatMessage>) {
      this.patchMessageIn(this.activeId, index, patch)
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
        conv.title = toTitle(firstUser.content)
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
