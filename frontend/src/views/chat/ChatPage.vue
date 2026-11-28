<template>
  <div class="app-shell" :class="{ 'sidebar-open': sidebarOpen }">
    <div class="scrim" @click="sidebarOpen = false"></div>

    <!-- ============ 左侧：会话列表 ============ -->
    <aside class="sidebar">
      <div class="brand">
        <div class="brand-mark">
          <svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
            <path d="M12 3l7 9-7 9-7-9z" fill="#fff" opacity="0.95" />
          </svg>
        </div>
        <div class="brand-text">
          <span class="brand-name">Mini Agent</span>
          <span class="brand-sub">Runtime Console</span>
        </div>
      </div>

      <button class="new-chat" type="button" @click="newConversation">
        <svg viewBox="0 0 24 24" width="14" height="14" aria-hidden="true">
          <path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
        </svg>
        新建对话
      </button>

      <div class="section-label">
        <span>对话</span>
        <span class="section-count">{{ chat.conversations.length }}</span>
      </div>

      <nav class="conv-list">
        <button
          v-for="conv in chat.conversations"
          :key="conv.id"
          type="button"
          class="conv-item"
          :class="{ active: conv.id === chat.activeId }"
          @click="openConversation(conv.id)"
        >
          <span class="conv-title">{{ conv.title }}</span>
          <span class="conv-del" title="删除对话" @click.stop="removeConversation(conv.id)">
            <svg viewBox="0 0 24 24" width="12" height="12" aria-hidden="true">
              <path
                d="M6 6l12 12M18 6L6 18"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
              />
            </svg>
          </span>
        </button>
        <p v-if="!chat.conversations.length" class="conv-empty">还没有对话，点击上方新建</p>
      </nav>

      <div class="sidebar-foot">
        <div class="status-row">
          <span class="status-dot" :class="online ? 'is-online' : 'is-offline'"></span>
          <span>{{ online ? '后端已连接' : '后端未连接' }}</span>
        </div>
        <div class="user-row">
          <span class="avatar-mini">{{ auth.initial }}</span>
          <span class="user-id" :title="auth.displayName">{{ auth.displayName }}</span>
          <button class="logout-btn" type="button" title="退出登录" @click="handleLogout">
            <svg viewBox="0 0 24 24" width="13" height="13" aria-hidden="true">
              <path
                d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 8l-4 4 4 4M6 12h9"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                fill="none"
              />
            </svg>
          </button>
        </div>
      </div>
    </aside>

    <!-- ============ 右侧：对话主区 ============ -->
    <main class="workspace">
      <header class="topbar">
        <button class="icon-btn menu-btn" type="button" @click="sidebarOpen = true">
          <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true">
            <path
              d="M4 7h16M4 12h16M4 17h16"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
            />
          </svg>
        </button>

        <div class="title-block">
          <h1 :title="currentTitle">{{ currentTitle }}</h1>
          <p>{{ subtitle }}</p>
        </div>

        <div class="top-actions">
          <span v-if="syncing" class="sync-chip">
            <span class="sync-spinner"></span>
            同步历史
          </span>
          <el-select
            v-model="selectedAgentId"
            size="small"
            placeholder="选择 Agent"
            class="agent-select"
            :loading="agentLoading"
          >
            <el-option v-for="a in agents" :key="a.id" :label="a.name" :value="a.id" />
          </el-select>
          <el-select
            v-if="collabMode"
            v-model="secondAgentId"
            size="small"
            placeholder="下游 Agent"
            class="agent-select"
            :loading="agentLoading"
          >
            <el-option
              v-for="a in agents"
              :key="a.id"
              :label="a.name"
              :value="a.id"
              :disabled="a.id === selectedAgentId"
            />
          </el-select>
          <el-switch
            v-model="collabMode"
            size="small"
            inline-prompt
            active-text="协作"
            inactive-text="单"
            :disabled="agents.length < 2 || sending"
            :title="
              agents.length < 2
                ? '至少需要两个 Agent 才能协作'
                : '开启后串行执行：上游 Agent 的输出作为下游 Agent 的输入'
            "
          />
          <!-- 列表为空时由用户显式初始化，避免多标签页隐式并发创建重复 Agent -->
          <el-button
            v-if="!agents.length && !agentLoading"
            size="small"
            type="primary"
            @click="createDefaultAgent"
          >
            初始化 Agent
          </el-button>
        </div>
      </header>

      <section ref="bodyRef" class="thread">
        <div v-if="currentMessages.length" class="thread-inner">
          <article
            v-for="(m, i) in currentMessages"
            :key="m.id ?? 'local-' + i"
            class="msg"
            :class="m.role"
          >
            <div class="msg-avatar" :class="m.role">
              {{ m.role === 'user' ? auth.initial : 'AI' }}
            </div>

            <div class="msg-main">
              <p v-if="m.agentLabel" class="msg-label">{{ m.agentLabel }}</p>
              <template v-if="m.role === 'assistant'">
                <div v-if="m.loading" class="bubble assistant">
                  <div class="thinking">
                    <span class="dot"></span><span class="dot"></span><span class="dot"></span>
                    <span class="thinking-text">{{ m.stepText || 'Agent 正在规划并执行…' }}</span>
                  </div>
                </div>
                <div
                  v-else
                  class="bubble assistant"
                  :class="{ 'is-failed': m.failed, 'is-streaming': m.streaming }"
                >
                  <MarkdownView :content="m.content" />
                </div>
              </template>

              <div v-else class="bubble user">{{ m.content }}</div>

              <div v-if="!m.loading" class="msg-foot">
                <span v-if="m.failed" class="chip is-danger">失败</span>
                <span v-if="m.truncated && !m.failed" class="chip is-warn">回答不完整</span>
                <span v-if="m.duration" class="chip">{{ m.duration }} ms</span>
                <span v-if="m.planStatus" class="chip">计划 {{ planStatusLabel(m.planStatus) }}</span>
                <span v-if="m.modelName" class="chip">{{ m.modelName }}</span>
                <span v-if="m.toolCalls" class="chip">{{ m.toolCalls }} 次工具</span>
                <span v-if="m.tokenUsage" class="chip">{{ m.tokenUsage }} tokens</span>
                <button
                  v-if="m.traceId"
                  type="button"
                  class="chip is-action"
                  title="查看执行轨迹"
                  @click="openTrace(m.traceId)"
                >
                  trace {{ m.traceId.slice(0, 8) }}
                </button>
                <span v-if="m.createTime" class="chip is-quiet">{{ formatTime(m.createTime) }}</span>
              </div>
            </div>
          </article>
        </div>

        <div v-else class="welcome">
          <div class="welcome-mark">
            <svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true">
              <path d="M12 3l7 9-7 9-7-9z" fill="#fff" opacity="0.95" />
            </svg>
          </div>
          <h2>开始一次 Agent 执行</h2>
          <p>描述你的运维问题，Agent 会自动规划步骤、调用工具并给出结论。</p>
          <div class="suggestions">
            <button
              v-for="s in suggestions"
              :key="s"
              type="button"
              class="suggestion"
              @click="useSuggestion(s)"
            >
              {{ s }}
            </button>
          </div>
        </div>
      </section>

      <footer class="composer">
        <div class="composer-box">
          <textarea
            ref="inputRef"
            v-model="draft"
            class="composer-input"
            rows="1"
            placeholder="描述你的需求，Agent 会规划并执行"
            :disabled="sending"
            @keydown.enter.exact.prevent="send"
            @keydown.shift.enter.prevent="draft += '\n'"
          ></textarea>
          <button
            class="send-btn"
            type="button"
            :disabled="sending || !draft.trim()"
            :title="sending ? '执行中' : '发送'"
            @click="send"
          >
            <span v-if="sending" class="spinner"></span>
            <svg v-else viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
              <path
                d="M5 12h13M12 5l7 7-7 7"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>
          </button>
        </div>
        <div class="composer-hint">
          <span>Enter 发送 · Shift + Enter 换行</span>
          <span>{{ sending ? '执行中，请稍候' : '消息会自动同步到服务端' }}</span>
        </div>
      </footer>
    </main>

    <!-- ============ 执行轨迹抽屉（M2 Trace）============ -->
    <el-drawer v-model="traceOpen" direction="rtl" size="560px">
      <template #header>
        <div class="trace-head">
          <span class="trace-title">执行轨迹</span>
          <span v-if="traceDetail" class="trace-id">{{ traceDetail.traceId.slice(0, 8) }}</span>
          <button
            v-if="traceDetail"
            type="button"
            class="trace-copy"
            @click="copy(traceDetail.traceId)"
          >
            复制完整 ID
          </button>
        </div>
      </template>

      <div v-if="traceLoading" class="trace-hint">正在加载轨迹…</div>
      <div v-else-if="traceError" class="trace-hint is-error">{{ traceError }}</div>

      <template v-else-if="traceDetail">
        <div class="trace-summary">
          <span class="chip" :class="traceDetail.success ? '' : 'is-danger'">
            {{ planStatusLabel(traceDetail.status) || (traceDetail.success ? '已完成' : '失败') }}
          </span>
          <span class="chip">{{ traceDetail.durationMs }} ms</span>
          <span v-if="traceDetail.modelName" class="chip">{{ traceDetail.modelName }}</span>
          <span v-if="traceDetail.promptTokens != null" class="chip">
            ↑{{ traceDetail.promptTokens }} ↓{{ traceDetail.completionTokens ?? 0 }}
          </span>
        </div>

        <p class="trace-goal">{{ traceDetail.goal || traceDetail.userInput }}</p>

        <div v-if="!traceDetail.steps.length" class="trace-hint">
          本次执行没有调用工具{{ traceDetail.success ? '' : '（在规划阶段就失败了）' }}
        </div>

        <ol v-else class="trace-steps">
          <li
            v-for="step in traceDetail.steps"
            :key="step.stepIndex"
            class="trace-step"
            :class="{ 'is-failed': step.success === false }"
          >
            <div class="trace-step-head">
              <span class="trace-index">{{ step.stepIndex + 1 }}</span>
              <span class="trace-name">{{ step.name || step.action }}</span>
              <span class="chip" :class="step.success ? '' : 'is-danger'">
                {{ step.success ? '成功' : '失败' }}
              </span>
              <span v-if="step.retryCount" class="chip is-warn">重试 {{ step.retryCount }}</span>
              <span class="trace-dur">{{ step.durationMs }} ms</span>
            </div>

            <div class="trace-meta">
              <code>{{ step.action }}</code>
              <span v-if="step.toolName">· {{ step.toolName }}</span>
              <span v-if="step.selectionSource">· {{ step.selectionSource }}</span>
            </div>

            <p v-if="step.selectionReason" class="trace-line is-quiet">
              选择理由：{{ step.selectionReason }}
            </p>
            <p v-if="step.reflection" class="trace-line is-reflection">
              反思：{{ step.reflection }}
            </p>
            <p v-if="step.errorMessage" class="trace-line is-error">{{ step.errorMessage }}</p>

            <details v-if="step.inputJson || step.outputJson" class="trace-io">
              <summary>入参 / 出参</summary>
              <pre v-if="step.inputJson" class="trace-json">{{ prettyJson(step.inputJson) }}</pre>
              <pre v-if="step.outputJson" class="trace-json">{{ prettyJson(step.outputJson) }}</pre>
            </details>
          </li>
        </ol>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createAgent, getTrace, listAgents, runChain } from '@/api'
import { streamRuntimeExecute } from '@/api/stream'
import { useAuthStore } from '@/stores/auth'
import { useChatStore } from '@/stores/chat'
import { planStatusLabel } from '@/utils/planStatus'
import type { Agent, ChainResult, ChainStage, TraceDetail } from '@/types'
import MarkdownView from '@/components/MarkdownView.vue'

const chat = useChatStore()
const auth = useAuthStore()
const router = useRouter()

// 会话缓存按用户隔离：必须在任何读写前绑定，否则会读到上一个账号的本地记录
chat.bindUser(String(auth.user?.id ?? ''))

/** 空列表时用于初始化的默认 Agent */
const DEFAULT_AGENT = {
  name: '服务器监控Agent',
  description: '分析服务器 CPU / 内存异常并生成报告',
  systemPrompt: '你是一个服务器运维助手，负责分析服务器指标异常'
}

const suggestions = [
  '分析 server-001 的 CPU 异常并生成报告',
  '全面体检 server-003，重点看内存和磁盘',
  '查一下 server-002 现在的负载情况'
]

const agents = ref<Agent[]>([])
const agentLoading = ref(false)
const selectedAgentId = ref<number | null>(null)
/** 协作模式：开启后按「上游 → 下游」串行执行两个 Agent */
const collabMode = ref(false)
const secondAgentId = ref<number | null>(null)
const draft = ref('')
/** 正在流式执行的会话 id 列表（按会话互斥，而不是全局互斥） */
const runningConversations = ref<string[]>([])
const syncing = ref(false)
const online = ref(false)
const sidebarOpen = ref(false)
const bodyRef = ref<HTMLElement | null>(null)
const inputRef = ref<HTMLTextAreaElement | null>(null)

/** 轨迹抽屉：按需加载，不随消息列表预取 */
const traceOpen = ref(false)
const traceLoading = ref(false)
const traceError = ref('')
const traceDetail = ref<TraceDetail | null>(null)

/** 每个会话一个中止句柄：删会话或卸载页面时终止流 */
const controllers = new Map<string, AbortController>()

const currentConvId = computed(() => chat.active?.id || '')
/** 当前会话是否正在执行——切到别的会话时输入框应当可用 */
const sending = computed(() => runningConversations.value.includes(currentConvId.value))

const currentMessages = computed(() => chat.active?.messages || [])
const currentTitle = computed(() => chat.active?.title || 'Mini Agent')
const subtitle = computed(() => {
  if (syncing.value) return '正在同步服务端历史…'
  const count = currentMessages.value.length
  return count ? `${count} 条消息` : '新会话'
})

const scrollToBottom = async () => {
  await nextTick()
  if (bodyRef.value) {
    bodyRef.value.scrollTop = bodyRef.value.scrollHeight
  }
}

const resizeInput = async () => {
  await nextTick()
  const el = inputRef.value
  if (!el) return
  // 空内容回到单行高度，避免窄屏下 placeholder 换行被裁切
  if (!el.value) {
    el.style.height = 'auto'
    return
  }
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 160) + 'px'
}

watch(() => chat.activeId, scrollToBottom)
watch(draft, resizeInput)

function formatTime(iso?: string | null): string {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  const hh = String(d.getHours()).padStart(2, '0')
  const mm = String(d.getMinutes()).padStart(2, '0')
  return `${hh}:${mm}`
}

async function copy(text?: string) {
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制')
  } catch {
    ElMessage.warning('浏览器不允许访问剪贴板')
  }
}

/**
 * 退出登录
 * <p>
 * 确认框不是多余步骤：聊到一半误点退出，正在跑的流式请求会被中断。
 */
async function handleLogout() {
  try {
    await ElMessageBox.confirm('退出后需要重新登录才能继续对话。', '退出登录', {
      confirmButtonText: '退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }

  await auth.logout()
  chat.bindUser('')
  await router.replace('/login')
}

/**
 * 打开执行轨迹
 * <p>
 * 先开抽屉再请求：加载态直接显示在抽屉里，避免用户点了 trace 却没有反馈。
 * 切换会话时不清空，方便对比；重新点击会覆盖。
 */
async function openTrace(traceId?: string) {
  if (!traceId) return
  traceOpen.value = true
  traceLoading.value = true
  traceError.value = ''
  traceDetail.value = null
  try {
    const res = await getTrace(traceId)
    traceDetail.value = res.data.data
  } catch (e) {
    traceError.value = e instanceof Error ? e.message : '加载执行轨迹失败'
  } finally {
    traceLoading.value = false
  }
}

/** 后端存的是 JSON 字符串（可能被截断），能格式化就格式化，不能就原样展示 */
function prettyJson(raw?: string | null): string {
  if (!raw) return ''
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

const loadAgents = async () => {
  agentLoading.value = true
  try {
    const res = await listAgents()
    agents.value = res.data.data || []
    online.value = true
    // 优先沿用会话记录的 Agent，其次第一个
    const remembered = chat.active?.agentId
    if (remembered && agents.value.some((a) => a.id === remembered)) {
      selectedAgentId.value = remembered
    } else if (agents.value.length) {
      selectedAgentId.value = agents.value[0].id
    }
    // 下游 Agent 默认取「不是当前这个」的第一个，省一次手动选择
    const other = agents.value.find((a) => a.id !== selectedAgentId.value)
    secondAgentId.value = other ? other.id : null
  } catch {
    online.value = false
    ElMessage.error('无法连接后端服务，请确认后端已启动')
  } finally {
    agentLoading.value = false
  }
}

/** 显式初始化默认 Agent（仅在列表为空且用户主动触发时执行） */
const createDefaultAgent = async () => {
  if (agentLoading.value || agents.value.length) return
  agentLoading.value = true
  try {
    const created = await createAgent(DEFAULT_AGENT)
    agents.value = [created.data.data]
    selectedAgentId.value = created.data.data.id
    online.value = true
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '创建默认 Agent 失败')
  } finally {
    agentLoading.value = false
  }
}

/** 从服务端补齐当前会话历史；失败时保留本地缓存，不打断使用 */
const syncActive = async () => {
  if (!chat.active) return
  syncing.value = true
  const result = await chat.syncFromServer()
  syncing.value = false
  if (result === 'synced') scrollToBottom()
}

const openConversation = async (id: string) => {
  chat.select(id)
  sidebarOpen.value = false
  const conv = chat.conversations.find((c) => c.id === id)
  if (conv?.agentId && agents.value.some((a) => a.id === conv.agentId)) {
    selectedAgentId.value = conv.agentId
  }
  await syncActive()
}

const newConversation = () => {
  chat.createConversation(selectedAgentId.value ?? undefined)
  sidebarOpen.value = false
  scrollToBottom()
}

const removeConversation = async (id: string) => {
  try {
    await ElMessageBox.confirm(
      '删除后本地会话记录会移除，服务端已保存的消息仍会保留（暂不提供删除接口）。',
      '删除对话',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  // 该会话可能正在流式执行，先终止，避免回调往已删除的会话里写
  controllers.get(id)?.abort()
  chat.deleteConversation(id)
  scrollToBottom()
}

const useSuggestion = (text: string) => {
  draft.value = text
  resizeInput()
  inputRef.value?.focus()
}

const send = async () => {
  const text = draft.value.trim()
  if (!text) return
  const agentId = selectedAgentId.value
  if (!agentId) {
    ElMessage.warning(online.value ? '未选择 Agent' : '后端未连接，无法执行')
    return
  }

  // 协作模式走另一条链路：非流式、两个 Agent 串行，结果按阶段分条展示
  if (collabMode.value) {
    const second = secondAgentId.value
    if (!second || second === agentId) {
      ElMessage.warning('协作模式需要选择两个不同的 Agent')
      return
    }
    await sendChain(text, agentId, second)
    return
  }

  const conv = chat.ensureActive(agentId)
  // 按会话互斥：同一会话不能并发执行，但切到别的会话不受影响
  if (runningConversations.value.includes(conv.id)) return
  conv.agentId = agentId

  // 关键：捕获会话 id。回答要跑十几秒，期间用户可能切走，
  // 后续所有写入都必须按这个 id 定位，不能依赖 store 的 activeId。
  const convId = conv.id

  chat.addMessage({ role: 'user', content: text })
  chat.addMessage({ role: 'assistant', content: '', loading: true, streaming: true })
  const index = conv.messages.length - 1

  draft.value = ''
  runningConversations.value = [...runningConversations.value, convId]
  await resizeInput()
  scrollToBottom()

  const controller = new AbortController()
  controllers.set(convId, controller)

  // 渲染节流：增量先攒着，每个动画帧刷一次，避免每来一个字就重渲染一次 markdown
  let pending = ''
  let scheduled = false
  let sawAnswer = false

  const flush = () => {
    scheduled = false
    if (!pending) return
    const delta = pending
    pending = ''
    chat.appendMessageContent(convId, index, delta)
    if (chat.activeId === convId) scrollToBottom()
  }

  const schedule = () => {
    if (scheduled) return
    scheduled = true
    requestAnimationFrame(flush)
  }

  try {
    await streamRuntimeExecute(
      {
        agentId,
        conversationId: conv.backendId,
        userInput: text,
        source: 'WEB'
      },
      {
        onPlan: (plan) => {
          // 空计划不会触发任何 step 事件，不换文案就会一直停在「正在规划并执行…」
          if (!plan.steps || plan.steps.length === 0) {
            chat.patchMessageIn(convId, index, { stepText: '正在组织回答…' })
          }
        },
        onStep: (step) => {
          if (step.status !== 'RUNNING' || step.index === undefined || step.total === undefined) return
          const label = step.name || step.action || ''
          chat.patchMessageIn(convId, index, {
            stepText: `正在执行第 ${step.index + 1}/${step.total} 步${label ? '：' + label : ''}`
          })
        },
        onAnswer: (delta) => {
          if (!delta) return
          if (!sawAnswer) {
            // 第一个字到了就撤掉三点动画，开始逐字显示
            sawAnswer = true
            chat.patchMessageIn(convId, index, { loading: false })
          }
          pending += delta
          schedule()
        },
        onDone: (payload) => {
          flush()
          const convNow = chat.conversations.find((c) => c.id === convId)
          const streamed = convNow?.messages[index]?.content || ''
          chat.patchMessageIn(convId, index, {
            // done.data 是完整回答：漏收某个帧时用它兜底，避免少字
            content: payload.data || streamed,
            loading: false,
            streaming: false,
            failed: false,
            truncated: Boolean(payload.truncated),
            traceId: payload.traceId,
            duration: payload.duration,
            planStatus: payload.planStatus ?? undefined,
            tokenUsage: payload.tokenUsage ?? null,
            modelName: payload.modelName ?? null,
            toolCalls: payload.toolCalls ?? null
          })
          online.value = true
          chat.persist()
        },
        onError: (payload) => {
          flush()
          const convNow = chat.conversations.find((c) => c.id === convId)
          const streamed = convNow?.messages[index]?.content || ''
          chat.patchMessageIn(convId, index, {
            // 已经出来的内容保留，只是标记不完整；一个字都没有才显示失败原因
            content: streamed || `执行失败：${payload.message}`,
            loading: false,
            streaming: false,
            failed: !streamed,
            truncated: true,
            traceId: payload.traceId
          })
          chat.persist()
        }
      },
      controller.signal
    )
  } catch (e) {
    flush()
    if (e instanceof Error && e.name === 'AbortError') {
      // 主动中止（删会话 / 离开页面）：保留已收到的内容，不报错
      chat.patchMessageIn(convId, index, { loading: false, streaming: false, truncated: true })
      return
    }
    const detail = e instanceof Error ? e.message : ''
    const convNow = chat.conversations.find((c) => c.id === convId)
    const streamed = convNow?.messages[index]?.content || ''
    chat.patchMessageIn(convId, index, {
      content: streamed || `执行失败：${detail || '请求失败，请确认后端服务已启动。'}`,
      loading: false,
      streaming: false,
      failed: !streamed,
      truncated: true
    })
    if (!detail || detail.includes('Failed to fetch') || detail === 'Network Error') {
      online.value = false
    }
  } finally {
    controllers.delete(convId)
    runningConversations.value = runningConversations.value.filter((id) => id !== convId)
    chat.persist()
    if (chat.activeId === convId) scrollToBottom()
  }
}

/**
 * 协作模式：两个 Agent 串行执行
 * <p>
 * 与单 Agent 的差异：
 * - 走 /api/orchestration/execute，非流式（阶段结果要等整条链跑完）
 * - 不传 conversationId：中间输出会被注入成下游的 userInput，
 *   写进用户会话会把这类合成提示词混入历史，交给后端用 chainId 兜底
 * - 结果按阶段分成多条消息，每条带「阶段 N · Agent 名」标签
 */
async function sendChain(text: string, firstId: number, secondId: number) {
  const conv = chat.ensureActive(firstId)
  if (runningConversations.value.includes(conv.id)) return
  conv.agentId = firstId
  const convId = conv.id

  chat.addMessage({ role: 'user', content: text })
  chat.addMessage({ role: 'assistant', content: '', loading: true, stepText: '双 Agent 协作执行中…' })
  const index = conv.messages.length - 1

  draft.value = ''
  runningConversations.value = [...runningConversations.value, convId]
  await resizeInput()
  scrollToBottom()

  try {
    const res = await runChain({ agentIds: [firstId, secondId], userInput: text })
    renderChain(convId, index, res.data.data)
    online.value = true
  } catch (e) {
    // 阶段失败时后端仍回传已执行的阶段，优先展示它，而不是一句笼统的失败
    const partial = (e as { data?: ChainResult }).data
    if (partial?.stages?.length) {
      renderChain(convId, index, partial)
    } else {
      const detail = e instanceof Error ? e.message : '协作请求失败'
      chat.patchMessageIn(convId, index, {
        content: `协作失败：${detail}`,
        loading: false,
        streaming: false,
        failed: true
      })
    }
  } finally {
    runningConversations.value = runningConversations.value.filter((id) => id !== convId)
    chat.persist()
    if (chat.activeId === convId) scrollToBottom()
  }
}

/** 把一条链的阶段铺成消息：第一阶段占用 loading 占位，其余追加在后面 */
function renderChain(convId: string, index: number, chain: ChainResult) {
  const stages = chain.stages || []
  const first = stages[0]
  if (!first) {
    chat.patchMessageIn(convId, index, {
      content: '协作未产生任何阶段',
      loading: false,
      streaming: false,
      failed: true
    })
    return
  }

  chat.patchMessageIn(convId, index, {
    content: stageText(first),
    loading: false,
    streaming: false,
    failed: !first.success,
    agentLabel: `阶段 ${first.index + 1} · ${first.agentName}`,
    traceId: first.traceId,
    duration: first.durationMs
  })

  stages.slice(1).forEach((stage) => {
    chat.appendMessageIn(convId, {
      role: 'assistant',
      content: stageText(stage),
      failed: !stage.success,
      agentLabel: `阶段 ${stage.index + 1} · ${stage.agentName}`,
      traceId: stage.traceId,
      duration: stage.durationMs
    })
  })
}

function stageText(stage: ChainStage): string {
  if (stage.output) return stage.output
  return stage.success ? '（该阶段没有文本输出）' : `阶段失败：${stage.errorMessage || '未知原因'}`
}

onMounted(async () => {  await loadAgents()
  // 优先回到上次打开的会话，避免每次刷新都新建空对话
  chat.restoreActive()
  if (!chat.active) {
    chat.createConversation(selectedAgentId.value ?? undefined)
  } else {
    await syncActive()
  }
  scrollToBottom()
  resizeInput()
  // 视口变化后重新计算输入框高度，避免窄屏换行被裁切
  window.addEventListener('resize', resizeInput)
})

onUnmounted(() => {
  window.removeEventListener('resize', resizeInput)
  // 离开页面时终止所有在途的流；服务端仍会跑完并落库
  controllers.forEach((controller) => controller.abort())
  controllers.clear()
})
</script>

<style scoped>
/* ================= 布局骨架 ================= */
.app-shell {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--bg);
}

.scrim {
  display: none;
}

/* ================= 左侧边栏 ================= */
.sidebar {
  width: 264px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  padding: 18px 12px 12px;
  color: #e2e8f0;
  background:
    radial-gradient(120% 90% at 0% 0%, rgba(99, 102, 241, 0.22) 0%, transparent 55%),
    linear-gradient(180deg, #101728 0%, #0b1120 55%, #070c17 100%);
  border-right: 1px solid rgba(255, 255, 255, 0.06);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 8px 18px;
}

.brand-mark {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, var(--brand-1) 0%, var(--brand-2) 100%);
  box-shadow: 0 8px 18px -8px rgba(99, 102, 241, 0.9);
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.brand-name {
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.2px;
}

.brand-sub {
  font-size: 11px;
  color: #7c8aa5;
  letter-spacing: 0.4px;
}

.new-chat {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 0 4px 18px;
  padding: 10px 12px;
  font-size: 13.5px;
  font-weight: 500;
  color: #e8ecf6;
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 11px;
  cursor: pointer;
  transition: all 0.18s ease;
}

.new-chat:hover {
  background: linear-gradient(135deg, rgba(99, 102, 241, 0.9), rgba(139, 92, 246, 0.9));
  border-color: transparent;
  box-shadow: 0 10px 22px -12px rgba(99, 102, 241, 0.9);
}

.section-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 10px 8px;
  font-size: 11px;
  font-weight: 500;
  letter-spacing: 1px;
  text-transform: uppercase;
  color: #6b7a95;
}

.section-count {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.08);
  font-size: 10.5px;
  display: flex;
  align-items: center;
  justify-content: center;
  letter-spacing: 0;
}

.conv-list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 0 2px;
}

.conv-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 9px 10px 9px 12px;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: #9aa8c0;
  font-size: 13.5px;
  text-align: left;
  cursor: pointer;
  transition: all 0.16s ease;
}

.conv-item::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  width: 2px;
  height: 0;
  border-radius: 2px;
  background: linear-gradient(180deg, var(--brand-1), var(--brand-2));
  transform: translateY(-50%);
  transition: height 0.18s ease;
}

.conv-item:hover {
  background: rgba(255, 255, 255, 0.05);
  color: #dbe3f2;
}

.conv-item.active {
  background: rgba(99, 102, 241, 0.16);
  color: #fff;
}

.conv-item.active::before {
  height: 18px;
}

.conv-title {
  flex: 1;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.conv-del {
  flex-shrink: 0;
  width: 20px;
  height: 20px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  color: #6b7a95;
  opacity: 0;
  transition: all 0.16s ease;
}

.conv-item:hover .conv-del {
  opacity: 1;
}

.conv-del:hover {
  background: rgba(239, 68, 68, 0.18);
  color: #fca5a5;
}

.conv-empty {
  padding: 14px 12px;
  font-size: 12.5px;
  line-height: 1.6;
  color: #5d6b85;
}

.sidebar-foot {
  margin-top: 10px;
  padding: 12px 10px 4px;
  border-top: 1px solid rgba(255, 255, 255, 0.07);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.status-row {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 11.5px;
  color: #7c8aa5;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.status-dot.is-online {
  background: var(--ok);
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.16);
}

.status-dot.is-offline {
  background: #64748b;
  box-shadow: 0 0 0 3px rgba(100, 116, 139, 0.16);
}

.user-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.04);
}

.avatar-mini {
  width: 24px;
  height: 24px;
  flex-shrink: 0;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
}

.user-id {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: #94a3b8;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.logout-btn {
  flex: none;
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border: none;
  border-radius: 8px;
  color: #94a3b8;
  background: transparent;
  cursor: pointer;
  transition: background 0.16s ease, color 0.16s ease;
}

.logout-btn:hover {
  color: #e2e8f0;
  background: rgba(255, 255, 255, 0.1);
}

/* ================= 右侧主区 ================= */
.workspace {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  height: 68px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 0 24px;
  background: rgba(255, 255, 255, 0.78);
  backdrop-filter: blur(14px);
  border-bottom: 1px solid var(--border);
}

.icon-btn {
  display: none;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: #fff;
  color: var(--text-2);
  cursor: pointer;
}

.title-block {
  flex: 1;
  min-width: 0;
}

.title-block h1 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--text);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.title-block p {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-3);
}

.top-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.sync-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--brand-1);
  background: var(--brand-soft);
  padding: 4px 10px;
  border-radius: 999px;
}

.sync-spinner {
  width: 10px;
  height: 10px;
  border: 1.5px solid rgba(99, 102, 241, 0.3);
  border-top-color: var(--brand-1);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

.agent-select {
  width: 168px;
}

:deep(.agent-select .el-select__wrapper) {
  border-radius: 10px;
  box-shadow: none;
  border: 1px solid var(--border);
  background: #fff;
  min-height: 34px;
  font-size: 13px;
  transition: border-color 0.18s ease, box-shadow 0.18s ease;
}

:deep(.agent-select .el-select__wrapper:hover) {
  border-color: #c7d2fe;
}

:deep(.agent-select .el-select__wrapper.is-focused) {
  border-color: var(--brand-1);
  box-shadow: 0 0 0 3px rgba(99, 102, 241, 0.12);
}

/* ================= 消息区 ================= */
.thread {
  flex: 1;
  overflow-y: auto;
  scroll-behavior: smooth;
  background:
    radial-gradient(820px 380px at 50% -160px, rgba(99, 102, 241, 0.1), transparent 70%),
    var(--bg);
}

.thread-inner {
  max-width: 820px;
  margin: 0 auto;
  padding: 28px 24px 12px;
  display: flex;
  flex-direction: column;
  gap: 26px;
}

.msg {
  display: flex;
  gap: 12px;
  animation: rise 0.3s ease both;
}

.msg.user {
  flex-direction: row-reverse;
}

.msg-avatar {
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: #fff;
}

.msg-avatar.assistant {
  background: linear-gradient(135deg, #1e293b, #0f172a);
  box-shadow: 0 0 0 3px rgba(99, 102, 241, 0.12);
}

.msg-avatar.user {
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
}

.msg-main {
  min-width: 0;
  max-width: 82%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.msg.user .msg-main {
  align-items: flex-end;
}

/* markdown 回答需要稳定宽度，否则表格会被挤成窄条 */
.msg.assistant .msg-main {
  width: 100%;
  max-width: 680px;
}

.bubble {
  font-size: 14.5px;
  line-height: 1.72;
  word-break: break-word;
}

.bubble.user {
  padding: 11px 15px;
  border-radius: 16px 16px 4px 16px;
  color: #fff;
  white-space: pre-wrap;
  background: linear-gradient(135deg, var(--brand-1) 0%, var(--brand-2) 100%);
  box-shadow: 0 12px 26px -16px rgba(99, 102, 241, 0.95);
}

.bubble.assistant {
  padding: 14px 16px;
  border-radius: 16px 16px 16px 4px;
  background: #fff;
  border: 1px solid var(--border);
  box-shadow: var(--shadow-sm);
  color: var(--text);
}

.bubble.assistant.is-failed {
  border-color: #fecaca;
  background: #fff7f7;
  color: #b91c1c;
}

/* 流式光标：贴在最后一段文字末尾，告诉用户还在写而不是卡住了 */
.bubble.assistant.is-streaming :deep(.markdown > *:last-child)::after {
  content: '';
  display: inline-block;
  width: 2px;
  height: 1em;
  margin-left: 2px;
  vertical-align: -2px;
  background: var(--brand-1, #6366f1);
  animation: caret-blink 1s steps(2, start) infinite;
}

@keyframes caret-blink {
  to {
    visibility: hidden;
  }
}

.msg-label {
  margin: 0 2px 6px;
  font-size: 11px;
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
}

.msg-foot {  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  padding: 0 2px;
}

.chip {
  font-size: 11px;
  line-height: 1;
  padding: 4px 8px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid var(--border);
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
}

.chip.is-quiet {
  background: transparent;
  border-color: transparent;
}

.chip.is-danger {
  color: #b91c1c;
  background: #fef2f2;
  border-color: #fecaca;
}

.chip.is-warn {
  color: #b45309;
  background: #fffbeb;
  border-color: #fde68a;
}

.chip.is-action {
  cursor: pointer;
  font-family: inherit;
  transition: all 0.16s ease;
}

.chip.is-action:hover {
  color: var(--brand-1);
  border-color: #c7d2fe;
  background: var(--brand-soft);
}

.thinking {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 22px;
}

.thinking .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--brand-1);
  animation: blink 1.2s infinite both;
}

.thinking .dot:nth-child(2) {
  animation-delay: 0.2s;
}
.thinking .dot:nth-child(3) {
  animation-delay: 0.4s;
}

.thinking-text {
  margin-left: 4px;
  font-size: 13px;
  color: var(--text-3);
}

/* ================= 空状态 ================= */
.welcome {
  height: 100%;
  max-width: 640px;
  margin: 0 auto;
  padding: 0 24px 60px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
}

.welcome-mark {
  width: 56px;
  height: 56px;
  border-radius: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
  box-shadow: 0 18px 36px -18px rgba(99, 102, 241, 0.9);
  margin-bottom: 18px;
}

.welcome h2 {
  margin: 0 0 8px;
  font-size: 20px;
  font-weight: 600;
  color: var(--text);
}

.welcome p {
  margin: 0 0 22px;
  font-size: 13.5px;
  line-height: 1.7;
  color: var(--text-3);
}

.suggestions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 8px;
}

.suggestion {
  padding: 9px 14px;
  font-size: 13px;
  color: var(--text-2);
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 999px;
  cursor: pointer;
  box-shadow: var(--shadow-sm);
  transition: all 0.18s ease;
}

.suggestion:hover {
  color: var(--brand-1);
  border-color: #c7d2fe;
  background: var(--brand-soft);
  transform: translateY(-1px);
}

/* ================= 输入区 ================= */
.composer {
  flex-shrink: 0;
  padding: 12px 24px 18px;
  background: linear-gradient(180deg, rgba(246, 247, 251, 0) 0%, var(--bg) 45%);
}

.composer-box {
  max-width: 820px;
  margin: 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 8px 8px 8px 16px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 16px;
  box-shadow: var(--shadow-md);
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.composer-box:focus-within {
  border-color: #c7d2fe;
  box-shadow: 0 0 0 4px rgba(99, 102, 241, 0.1), var(--shadow-md);
}

.composer-input {
  flex: 1;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  font-family: inherit;
  font-size: 14.5px;
  line-height: 1.6;
  color: var(--text);
  max-height: 160px;
  padding: 6px 0;
}

.composer-input::placeholder {
  color: #a8b3c7;
}

.send-btn {
  flex-shrink: 0;
  width: 38px;
  height: 38px;
  border: none;
  border-radius: 12px;
  color: #fff;
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
  box-shadow: 0 10px 20px -12px rgba(99, 102, 241, 0.95);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.16s ease, opacity 0.16s ease;
}

.send-btn:hover:not(:disabled) {
  transform: translateY(-1px);
}

.send-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
  box-shadow: none;
}

.spinner {
  width: 14px;
  height: 14px;
  border: 2px solid rgba(255, 255, 255, 0.4);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

.composer-hint {
  max-width: 820px;
  margin: 8px auto 0;
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 11.5px;
  color: var(--text-3);
}

@keyframes rise {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}

@keyframes blink {
  0%,
  80%,
  100% {
    opacity: 0.25;
  }
  40% {
    opacity: 1;
  }
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* ================= 响应式 ================= */
@media (max-width: 860px) {
  .sidebar {
    position: fixed;
    top: 0;
    bottom: 0;
    left: 0;
    z-index: 40;
    transform: translateX(-100%);
    transition: transform 0.26s ease;
    box-shadow: 24px 0 60px -30px rgba(8, 13, 24, 0.9);
  }

  .app-shell.sidebar-open .sidebar {
    transform: none;
  }

  .app-shell.sidebar-open .scrim {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 30;
    background: rgba(8, 13, 24, 0.45);
    backdrop-filter: blur(2px);
  }

  .menu-btn {
    display: inline-flex;
  }

  .topbar {
    padding: 0 16px;
    gap: 10px;
  }

  .agent-select {
    width: 132px;
  }

  .thread-inner {
    padding: 20px 16px 8px;
  }

  .msg-main {
    max-width: 88%;
  }

  .composer {
    padding: 10px 16px 14px;
  }

  .composer-hint span:last-child {
    display: none;
  }
}

/* ================= 执行轨迹抽屉 ================= */
.trace-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.trace-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--text);
}

.trace-id {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  color: var(--text-3);
}

.trace-copy {
  border: none;
  background: transparent;
  padding: 0;
  font-size: 11px;
  color: var(--brand-1);
  cursor: pointer;
}

.trace-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}

.trace-goal {
  margin: 0 0 16px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--text-2);
}

.trace-hint {
  padding: 18px 0;
  font-size: 13px;
  color: var(--text-3);
}

.trace-hint.is-error {
  color: #b91c1c;
}

.trace-steps {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.trace-step {
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 12px;
  background: #fff;
}

.trace-step.is-failed {
  border-color: #fecaca;
  background: #fffafa;
}

.trace-step-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.trace-index {
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: var(--brand-soft);
  color: var(--brand-1);
  font-size: 11px;
}

.trace-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text);
}

.trace-dur {
  margin-left: auto;
  font-size: 11px;
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
}

.trace-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--text-3);
}

.trace-meta code {
  padding: 1px 5px;
  border-radius: 4px;
  background: #f5f5f4;
  font-size: 11px;
}

.trace-line {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.6;
}

.trace-line.is-quiet {
  color: var(--text-3);
}

.trace-line.is-reflection {
  color: #6d28d9;
}

.trace-line.is-error {
  color: #b91c1c;
  white-space: pre-wrap;
  word-break: break-word;
}

.trace-io {
  margin-top: 10px;
  font-size: 12px;
}

.trace-io summary {
  cursor: pointer;
  color: var(--text-3);
}

.trace-json {
  margin: 8px 0 0;
  padding: 10px;
  max-height: 220px;
  overflow: auto;
  border-radius: 8px;
  background: #f8fafc;
  font-size: 11px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
