<template>
  <div class="chat-page">
    <!-- 顶部栏 -->
    <header class="chat-header">
      <div class="header-left">
        <span class="logo">◆</span>
        <span class="app-name">Mini Agent</span>
      </div>
      <div class="header-right">
        <el-select
          v-model="selectedAgentId"
          size="small"
          placeholder="选择 Agent"
          class="agent-select"
          :loading="agentLoading"
        >
          <el-option v-for="a in agents" :key="a.id" :label="a.name" :value="a.id" />
        </el-select>
      </div>
    </header>

    <!-- 消息区 -->
    <main class="chat-body" ref="bodyRef">
      <div class="messages" v-if="messages.length">
        <div v-for="(m, i) in messages" :key="i" class="message-row" :class="m.role">
          <div class="message-avatar" :class="m.role">
            {{ m.role === 'user' ? '我' : 'AI' }}
          </div>
          <div class="message-content">
            <div class="bubble" :class="m.role">
              <!-- AI 消息：加载中 / 报告文本 / 元信息 -->
              <template v-if="m.role === 'assistant'">
                <div v-if="m.loading" class="thinking">
                  <span class="dot"></span><span class="dot"></span><span class="dot"></span>
                  <span class="thinking-text">正在分析…</span>
                </div>
                <pre v-else class="assistant-text">{{ m.content }}</pre>
                <div v-if="m.meta" class="meta">{{ m.meta }}</div>
              </template>
              <!-- 用户消息 -->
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
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listAgents, createAgent, runtimeExecute } from '@/api'
import type { Agent, RuntimeResult } from '@/types'

interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  loading?: boolean
  meta?: string
}

const agents = ref<Agent[]>([])
const agentLoading = ref(false)
const selectedAgentId = ref<number | null>(null)
const messages = ref<ChatMessage[]>([])
const draft = ref('')
const sending = ref(false)
const bodyRef = ref<HTMLElement | null>(null)
const conversationId = 'web-' + Date.now()

const scrollToBottom = async () => {
  await nextTick()
  if (bodyRef.value) {
    bodyRef.value.scrollTop = bodyRef.value.scrollHeight
  }
}

const loadAgents = async () => {
  agentLoading.value = true
  try {
    const res = await listAgents()
    agents.value = res.data.data || []
    if (agents.value.length === 0) {
      // 无 Agent 时自动创建演示 Agent，保证开箱即用
      const created = await createAgent({
        name: '服务器监控Agent',
        description: '分析服务器CPU/内存异常并生成报告',
        systemPrompt: '你是一个服务器运维助手，负责分析服务器指标异常'
      })
      agents.value = [created.data.data]
    }
    selectedAgentId.value = agents.value[0].id
  } catch {
    ElMessage.error('无法连接后端服务，请确认后端已启动')
  } finally {
    agentLoading.value = false
  }
}

const send = async () => {
  const text = draft.value.trim()
  if (!text || sending.value) return
  if (!selectedAgentId.value) {
    ElMessage.warning('未选择 Agent')
    return
  }

  messages.value.push({ role: 'user', content: text })
  const assistant: ChatMessage = { role: 'assistant', content: '', loading: true }
  messages.value.push(assistant)
  draft.value = ''
  sending.value = true
  scrollToBottom()

  try {
    const res = await runtimeExecute({
      agentId: selectedAgentId.value,
      conversationId,
      userInput: text,
      source: 'WEB',
      userId: 'admin'
    })
    const result: RuntimeResult = res.data.data
    if (result.success) {
      assistant.content = typeof result.data === 'string' ? result.data : '执行完成'
      assistant.meta = `耗时 ${result.duration} ms · 计划 ${result.plan?.status ?? '未知'}`
    } else {
      assistant.content = `执行失败：${result.errorMessage || '未知错误'}`
      assistant.meta = result.plan ? `计划状态 ${result.plan.status}` : undefined
    }
  } catch {
    assistant.content = '请求失败，请确认后端服务已启动。'
  } finally {
    assistant.loading = false
    sending.value = false
    scrollToBottom()
  }
}

onMounted(loadAgents)
</script>

<style scoped>
.chat-page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #ffffff;
}

/* ---------- 顶部栏 ---------- */
.chat-header {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  border-bottom: 1px solid #e5e5e5;
  background: #ffffff;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.logo {
  color: #10a37f;
  font-size: 18px;
}

.app-name {
  font-size: 16px;
  font-weight: 600;
  color: #202123;
}

.agent-select {
  width: 160px;
}

/* ---------- 消息区 ---------- */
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

/* 加载中动画 */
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

/* 空状态 */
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

/* ---------- 输入区 ---------- */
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
