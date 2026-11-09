<template>
  <div class="chat-page">
    <!-- 左侧：对话管理 -->
    <aside class="sidebar">
      <div class="sidebar-header">
        <span class="logo">◆</span>
        <span class="app-name">Mini Agent</span>
      </div>

      <button class="new-chat-btn" @click="newConversation">
        <span class="plus-icon">✚</span>
        新建对话
      </button>

      <div class="conv-list">
        <div
          v-for="conv in chat.conversations"
          :key="conv.id"
          class="conv-item"
          :class="{ active: conv.id === chat.activeId }"
          @click="chat.select(conv.id)"
        >
          <span class="conv-title">{{ conv.title }}</span>
          <button
            class="conv-delete"
            title="删除对话"
            @click.stop="removeConversation(conv.id)"
          >
            ✕
          </button>
        </div>
      </div>

      <div class="sidebar-footer">
        <span class="footer-text">对话保存在本地浏览器</span>
      </div>
    </aside>

    <!-- 右侧：聊天主区域 -->
    <div class="chat-main">
      <!-- 顶部栏 -->
      <header class="chat-header">
        <span class="header-title">{{ currentTitle }}</span>
        <el-select
          v-model="selectedAgentId"
          size="small"
          placeholder="选择 Agent"
          class="agent-select"
          :loading="agentLoading"
        >
          <el-option v-for="a in agents" :key="a.id" :label="a.name" :value="a.id" />
        </el-select>
        <!-- 列表为空时由用户显式初始化，避免多标签页隐式并发创建重复 Agent -->
        <el-button
          v-if="!agents.length && !agentLoading"
          size="small"
          type="primary"
          @click="createDefaultAgent"
        >
          初始化默认 Agent
        </el-button>
      </header>

      <!-- 消息区 -->
      <main class="chat-body" ref="bodyRef">
        <div class="messages" v-if="currentMessages.length">
          <div v-for="(m, i) in currentMessages" :key="i" class="message-row" :class="m.role">
            <div class="message-avatar" :class="m.role">
              {{ m.role === 'user' ? '我' : 'AI' }}
            </div>
            <div class="message-content">
              <div class="bubble" :class="m.role">
                <template v-if="m.role === 'assistant'">
                  <div v-if="m.loading" class="thinking">
                    <span class="dot"></span><span class="dot"></span><span class="dot"></span>
                    <span class="thinking-text">正在分析…</span>
                  </div>
                  <pre v-else class="assistant-text">{{ m.content }}</pre>
                  <div v-if="m.meta" class="meta">{{ m.meta }}</div>
                </template>
                <template v-else>{{ m.content }}</template>
              </div>
            </div>
          </div>
        </div>
        <div v-else class="empty-state">
          <div class="empty-icon">◆</div>
          <p class="empty-title">你好，我是 Mini Agent 助手</p>
          <p class="empty-sub">试着问我：「分析服务器 CPU 异常，生成报告」</p>
        </div>
      </main>

      <!-- 输入区 -->
      <footer class="chat-footer">
        <div class="input-box">
          <textarea
            v-model="draft"
            class="chat-input"
            rows="1"
            placeholder="输入消息，Enter 发送，Shift+Enter 换行"
            :disabled="sending"
            @keydown.enter.exact.prevent="send"
            @keydown.shift.enter.prevent="draft += '\n'"
          ></textarea>
          <button class="send-btn" :disabled="sending || !draft.trim()" @click="send">
            <span v-if="sending" class="spinner"></span>
            <span v-else class="send-icon">➤</span>
          </button>
        </div>
        <p class="footer-note">Mini Agent Runtime · Agent 自动规划执行并生成报告</p>
      </footer>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { listAgents, createAgent, runtimeExecute } from '@/api'
import { useChatStore } from '@/stores/chat'
import type { Agent, RuntimeResult } from '@/types'

const chat = useChatStore()

/** 当前用户 ID，通过环境变量配置，避免硬编码 */
const CURRENT_USER_ID = import.meta.env.VITE_USER_ID || 'web-user'

/** 空列表时用于初始化的默认 Agent */
const DEFAULT_AGENT = {
  name: '服务器监控Agent',
  description: '分析服务器CPU/内存异常并生成报告',
  systemPrompt: '你是一个服务器运维助手，负责分析服务器指标异常'
}

const agents = ref<Agent[]>([])
const agentLoading = ref(false)
const selectedAgentId = ref<number | null>(null)
const draft = ref('')
const sending = ref(false)
const bodyRef = ref<HTMLElement | null>(null)

const currentMessages = computed(() => chat.active?.messages || [])
const currentTitle = computed(() => chat.active?.title || 'Mini Agent')

const scrollToBottom = async () => {
  await nextTick()
  if (bodyRef.value) {
    bodyRef.value.scrollTop = bodyRef.value.scrollHeight
  }
}

// 切换对话后滚动到底部
watch(() => chat.activeId, scrollToBottom)

const loadAgents = async () => {
  agentLoading.value = true
  try {
    const res = await listAgents()
    agents.value = res.data.data || []
    if (agents.value.length) {
      selectedAgentId.value = agents.value[0].id
    }
  } catch {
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
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '创建默认 Agent 失败')
  } finally {
    agentLoading.value = false
  }
}

const newConversation = () => {
  chat.createConversation()
  scrollToBottom()
}

const removeConversation = (id: string) => {
  chat.deleteConversation(id)
  scrollToBottom()
}

const send = async () => {
  const text = draft.value.trim()
  if (!text || sending.value) return
  if (!selectedAgentId.value) {
    ElMessage.warning('未选择 Agent')
    return
  }

  const conv = chat.ensureActive()
  const backendId = conv.backendId

  chat.addMessage({ role: 'user', content: text })
  chat.addMessage({ role: 'assistant', content: '', loading: true })
  draft.value = ''
  sending.value = true
  scrollToBottom()

  try {
    const res = await runtimeExecute({
      agentId: selectedAgentId.value,
      conversationId: backendId,
      userInput: text,
      source: 'WEB',
      userId: CURRENT_USER_ID
    })
    const result: RuntimeResult = res.data.data
    // 拦截器已保证 code === 0 才会走到这里，无需再判断 result.success
    chat.updateLastMessage({
      content: typeof result.data === 'string' ? result.data : '执行完成',
      loading: false,
      meta: `耗时 ${result.duration} ms · 计划 ${result.plan?.status ?? '未知'}`
    })
  } catch (e) {
    // 后端失败会以 code !== 0 + msg 返回，拦截器挂载 data 携带 RuntimeResult（含 plan/traceId）
    const detail = e instanceof Error ? e.message : ''
    const failure = (e as Error & { data?: RuntimeResult }).data
    const content =
      detail && detail !== 'Network Error' ? `执行失败：${detail}` : '请求失败，请确认后端服务已启动。'
    chat.updateLastMessage({
      content,
      loading: false,
      meta: failure?.plan ? `计划状态 ${failure.plan.status}` : undefined
    })
  } finally {
    sending.value = false
    scrollToBottom()
  }
}

onMounted(() => {
  loadAgents()
  if (!chat.active) {
    chat.createConversation()
  }
})
</script>

<style scoped>
.chat-page {
  display: flex;
  height: 100vh;
  background: #ffffff;
}

/* ================= 左侧对话管理 ================= */
.sidebar {
  width: 260px;
  flex-shrink: 0;
  background: #202123;
  color: #ececf1;
  display: flex;
  flex-direction: column;
}

.sidebar-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 16px;
}

.sidebar-header .logo {
  color: #10a37f;
  font-size: 18px;
}

.sidebar-header .app-name {
  font-size: 16px;
  font-weight: 600;
}

.new-chat-btn {
  margin: 0 12px 12px;
  padding: 10px 14px;
  border: 1px solid #4d4d52;
  border-radius: 8px;
  background: transparent;
  color: #ececf1;
  font-size: 14px;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
  transition: background 0.2s;
}

.new-chat-btn:hover {
  background: #2f3033;
}

.plus-icon {
  font-size: 14px;
}

.conv-list {
  flex: 1;
  overflow-y: auto;
  padding: 0 8px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.conv-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 14px;
  color: #d1d5db;
  cursor: pointer;
  gap: 8px;
  transition: background 0.15s;
}

.conv-item:hover {
  background: #2f3033;
}

.conv-item.active {
  background: #343541;
}

.conv-title {
  flex: 1;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.conv-delete {
  flex-shrink: 0;
  border: none;
  background: transparent;
  color: #8e8ea0;
  cursor: pointer;
  font-size: 12px;
  opacity: 0;
  transition: opacity 0.15s;
  border-radius: 4px;
  width: 22px;
  height: 22px;
  line-height: 1;
}

.conv-item:hover .conv-delete {
  opacity: 1;
}

.conv-delete:hover {
  background: #404045;
  color: #fff;
}

.sidebar-footer {
  padding: 12px 16px;
  border-top: 1px solid #3b3b40;
}

.footer-text {
  font-size: 12px;
  color: #6b6b73;
}

/* ================= 右侧聊天主区域 ================= */
.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.chat-header {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  border-bottom: 1px solid #e5e5e5;
  background: #ffffff;
}

.header-title {
  font-size: 16px;
  font-weight: 600;
  color: #202123;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.agent-select {
  width: 160px;
  flex-shrink: 0;
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  scroll-behavior: smooth;
}

.messages {
  max-width: 760px;
  margin: 0 auto;
  padding: 24px 20px;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.message-row {
  display: flex;
  gap: 12px;
}

.message-row.user {
  justify-content: flex-end;
}

.message-avatar {
  flex-shrink: 0;
  width: 30px;
  height: 30px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: #fff;
}

.message-avatar.assistant {
  background: #10a37f;
}

.message-avatar.user {
  background: #202123;
  order: 2;
}

.message-content {
  max-width: 85%;
}

.bubble {
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 15px;
  line-height: 1.7;
  word-break: break-word;
}

.bubble.assistant {
  background: #f7f7f8;
  color: #202123;
  border-top-left-radius: 2px;
}

.bubble.user {
  background: #10a37f;
  color: #fff;
  border-top-right-radius: 2px;
  white-space: pre-wrap;
}

.assistant-text {
  margin: 0;
  font-family: inherit;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 15px;
}

.meta {
  margin-top: 8px;
  font-size: 12px;
  color: #8e8ea0;
}

.thinking {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 20px;
}

.thinking .dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #10a37f;
  animation: blink 1.2s infinite both;
}

.thinking .dot:nth-child(2) { animation-delay: 0.2s; }
.thinking .dot:nth-child(3) { animation-delay: 0.4s; }

.thinking-text {
  font-size: 14px;
  color: #8e8ea0;
}

@keyframes blink {
  0%, 80%, 100% { opacity: 0.25; }
  40% { opacity: 1; }
}

.empty-state {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #8e8ea0;
  padding-bottom: 80px;
}

.empty-icon {
  font-size: 44px;
  color: #d9d9e3;
  margin-bottom: 12px;
}

.empty-title {
  font-size: 18px;
  color: #202123;
  margin: 0 0 6px;
}

.empty-sub {
  font-size: 14px;
  margin: 0;
}

.chat-footer {
  padding: 12px 20px 16px;
  border-top: 1px solid #e5e5e5;
  background: #ffffff;
}

.input-box {
  max-width: 760px;
  margin: 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  background: #fff;
  border: 1px solid #d9d9e3;
  border-radius: 12px;
  padding: 8px 8px 8px 16px;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.04);
  transition: border-color 0.2s;
}

.input-box:focus-within {
  border-color: #10a37f;
}

.chat-input {
  flex: 1;
  border: none;
  outline: none;
  resize: none;
  font-size: 15px;
  font-family: inherit;
  color: #202123;
  background: transparent;
  max-height: 160px;
  line-height: 1.6;
}

.chat-input::placeholder {
  color: #b6b6c0;
}

.send-btn {
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 8px;
  background: #10a37f;
  color: #fff;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: opacity 0.2s;
}

.send-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.send-icon {
  font-size: 16px;
  line-height: 1;
}

.spinner {
  width: 14px;
  height: 14px;
  border: 2px solid rgba(255, 255, 255, 0.4);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

.footer-note {
  max-width: 760px;
  margin: 10px auto 0;
  text-align: center;
  font-size: 12px;
  color: #b6b6c0;
}
</style>
