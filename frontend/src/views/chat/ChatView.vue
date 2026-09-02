<template>
  <div class="chat-view">
    <!-- 顶栏 -->
    <header class="chat-topbar">
      <button class="icon-btn mobile-menu-btn" type="button" @click="$emit('open-sidebar')" aria-label="打开侧栏">
        <el-icon :size="18"><Menu /></el-icon>
      </button>
      <span class="chat-title">{{ activeTitle }}</span>
      <div class="topbar-right">
        <el-select
          v-model="chat.selectedModel"
          class="model-select"
          value-key="name"
          placeholder="选择模型"
          :loading="modelLoading"
        >
          <el-option v-for="m in chat.llmModels" :key="m.name" :label="m.label" :value="m" />
        </el-select>
        <el-select
          v-if="chat.agents.length > 0"
          v-model="chat.selectedAgentId"
          class="agent-select"
          placeholder="选择 Agent"
          :loading="agentLoading"
        >
          <el-option v-for="agent in chat.agents" :key="agent.id" :label="agent.name" :value="agent.id" />
        </el-select>
      </div>
    </header>

    <!-- 消息流 -->
    <div ref="scrollRef" class="message-stream">
      <template v-if="chat.messages.length === 0">
        <div class="empty-state">
          <div class="empty-mark">
            <el-icon :size="26"><Promotion /></el-icon>
          </div>
          <h2 class="empty-title">你好，我是 Mini Agent</h2>
          <p class="empty-sub">选择顶部的 Agent 并输入任务，我将为你规划并执行</p>
          <div class="sample-row">
            <button v-for="s in samples" :key="s" type="button" class="sample-chip" @click="useSample(s)">
              {{ s }}
            </button>
          </div>
        </div>
      </template>

      <template v-else>
        <div v-for="msg in chat.messages" :key="msg.id" class="msg-row" :class="msg.role">
          <div class="msg-avatar" :class="msg.role">
            <el-icon :size="16">
              <User v-if="msg.role === 'user'" />
              <Promotion v-else />
            </el-icon>
          </div>
          <div class="msg-body">
            <div v-if="msg.role === 'user'" class="msg-bubble user">{{ msg.content }}</div>

            <template v-else>
              <div class="msg-bubble assistant">
                <!-- 尚未收到任何内容时显示打字指示器 -->
                <div v-if="msg.status === 'pending' && !msg.content" class="typing">
                  <span class="typing-dot"></span>
                  <span class="typing-dot"></span>
                  <span class="typing-dot"></span>
                  <span class="typing-text">正在执行</span>
                </div>
                <template v-else>
                  <div v-if="msg.status === 'error' && !msg.content" class="msg-error">
                    <el-icon :size="14"><WarningFilled /></el-icon>
                    <span>{{ msg.content }}</span>
                  </div>
                  <div v-else class="msg-content">
                    <pre class="report-text" :class="{ streaming: msg.status === 'pending' }">{{ msg.content }}</pre>
                    <div v-if="msg.steps && msg.steps.length" class="detail-block">
                      <button
                        class="detail-toggle"
                        type="button"
                        :class="{ open: detailOpen.has(msg.id) }"
                        @click="toggleDetail(msg)"
                      >
                        <span>执行详情（{{ doneCount(msg) }}/{{ msg.steps.length }}）</span>
                        <el-icon :size="14"><ArrowDown /></el-icon>
                      </button>
                      <div v-if="detailOpen.has(msg.id)" class="detail-body">
                        <div v-for="(step, index) in msg.steps" :key="step.stepId" class="detail-step">
                          <div class="detail-step-head">
                            <span class="step-index">Step {{ index + 1 }}</span>
                            <span class="step-name">{{ step.name }}</span>
                            <el-tag size="small" :type="statusType(step.status)">{{ step.status }}</el-tag>
                          </div>
                          <div class="detail-step-row">
                            <span class="step-action-chip">{{ step.action }}</span>
                            <span v-if="step.outputKey" class="step-output">→ {{ step.outputKey }}</span>
                          </div>
                          <pre v-if="step.result !== undefined && step.result !== null" class="step-result">
{{ formatValue(step.result) }}</pre>
                        </div>
                      </div>
                    </div>
                  </div>
                </template>
              </div>
            </template>
          </div>
        </div>
      </template>
    </div>

    <!-- 输入区 -->
    <div class="composer-wrap">
      <div class="composer">
        <textarea
          ref="inputRef"
          v-model="draft"
          class="composer-input"
          rows="1"
          placeholder="输入消息，Ctrl + Enter 发送"
          @keydown="onKeydown"
          @input="autoResize"
        />
        <button class="send-btn" type="button" :disabled="!canSend" @click="doSend" aria-label="发送">
          <el-icon :size="16"><Promotion /></el-icon>
        </button>
      </div>
      <p class="composer-hint">
        <template v-if="chat.selectedAgent">Agent：{{ chat.selectedAgent.name }} · </template>
        <template v-if="chat.selectedModel">模型：{{ chat.selectedModel.label }} · </template>
        Enter 发送
      </p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { ArrowDown, Menu, Promotion, User, WarningFilled } from '@element-plus/icons-vue'
import { useChatStore } from '@/stores/chat'
import type { ChatMessage } from '@/types'

defineEmits<{ (e: 'open-sidebar'): void }>()

const chat = useChatStore()
const draft = ref('')
const inputRef = ref<HTMLTextAreaElement | null>(null)
const scrollRef = ref<HTMLElement | null>(null)
const detailOpen = ref<Set<string>>(new Set())

const samples = [
  '分析服务器 CPU 异常，生成报告',
  '检查订单流程，找出执行失败的原因',
  '汇总本周运维工单并输出结论'
]

const activeTitle = computed(() => chat.activeConversation?.title || '新对话')
const isExecuting = computed(() =>
  chat.messages.some((m) => m.role === 'assistant' && m.status === 'pending')
)
const canSend = computed(
  () => draft.value.trim().length > 0 && !!chat.selectedModel && !isExecuting.value
)
const agentLoading = computed(() => chat.agents.length === 0 && !chat.backendOnline)
const modelLoading = computed(() => chat.llmModels.length === 0 && !chat.backendOnline)

const statusType = (s?: string) =>
  ({
    PENDING: 'info',
    RUNNING: 'primary',
    SUCCESS: 'success',
    FAILED: 'danger',
    SKIPPED: 'info',
    CREATED: 'info',
    STEP_EXECUTING: 'primary',
    FINISHED: 'success',
    REFLECTION: 'warning'
  }[s || ''] || 'info')

const doneCount = (msg: ChatMessage) =>
  (msg.steps || []).filter((s) => s.status === 'SUCCESS' || s.status === 'FINISHED').length

const formatValue = (value: unknown): string => {
  if (typeof value === 'string') return value
  return JSON.stringify(value, null, 2)
}

const toggleDetail = (msg: ChatMessage) => {
  const set = new Set(detailOpen.value)
  if (set.has(msg.id)) set.delete(msg.id)
  else set.add(msg.id)
  detailOpen.value = set
}

const scrollToBottom = async () => {
  await nextTick()
  if (scrollRef.value) scrollRef.value.scrollTop = scrollRef.value.scrollHeight
}

const autoResize = () => {
  const el = inputRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 200) + 'px'
}

const resetComposer = () => {
  draft.value = ''
  if (inputRef.value) inputRef.value.style.height = 'auto'
}

const onKeydown = (e: KeyboardEvent) => {
  // 回车发送（Shift+Enter 换行），兼容 Ctrl/Cmd+Enter
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    void doSend()
  } else if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
    e.preventDefault()
    void doSend()
  }
}

const doSend = async () => {
  if (!canSend.value) return
  const text = draft.value.trim()
  resetComposer()
  await chat.sendMessage(text)
  await scrollToBottom()
}

const useSample = (s: string) => {
  draft.value = s
  autoResize()
  void doSend()
}

watch(
  () => chat.activeId,
  () => {
    detailOpen.value = new Set()
    void scrollToBottom()
  }
)

watch(
  () => chat.messages.length,
  () => void scrollToBottom()
)

onMounted(() => {
  inputRef.value?.focus()
})
</script>

<style scoped>
.chat-view {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-width: 0;
}

/* ---------- Topbar ---------- */
.chat-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  height: 56px;
  flex-shrink: 0;
  padding: 0 20px;
  background: var(--app-surface);
  border-bottom: 1px solid var(--app-border);
}

.icon-btn {
  display: inline-grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border: none;
  cursor: pointer;
  color: var(--app-text-muted);
  background: transparent;
  border-radius: 7px;
  transition: color 0.15s ease, background 0.15s ease;
}

.icon-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.mobile-menu-btn {
  display: none;
}

.chat-title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--app-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.agent-select {
  width: 180px;
}

.model-select {
  width: 180px;
}

/* ---------- Message stream ---------- */
.message-stream {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 24px 20px 12px;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 80px 20px 40px;
  text-align: center;
}

.empty-mark {
  width: 56px;
  height: 56px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--app-accent);
  background: var(--app-accent-soft);
}

.empty-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--app-text);
}

.empty-sub {
  font-size: 13px;
  color: var(--app-text-muted);
}

.sample-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 12px;
  max-width: 520px;
}

.sample-chip {
  border: 1px solid var(--app-border-strong);
  background: var(--app-surface);
  color: var(--app-text-secondary);
  border-radius: 999px;
  padding: 6px 14px;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.15s ease, color 0.15s ease, background 0.15s ease;
}

.sample-chip:hover {
  border-color: var(--app-accent);
  color: var(--app-accent);
  background: var(--app-accent-soft);
}

/* ---------- Messages ---------- */
.msg-row {
  display: flex;
  gap: 12px;
  max-width: 820px;
  margin: 0 auto;
  padding: 14px 0;
}

.msg-avatar {
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
}

.msg-avatar.user {
  color: #fff;
  background: var(--app-accent);
}

.msg-avatar.assistant {
  color: var(--app-text-secondary);
  background: var(--app-hover);
  border: 1px solid var(--app-border-strong);
}

.msg-body {
  flex: 1;
  min-width: 0;
}

.msg-bubble.user {
  display: inline-block;
  max-width: 100%;
  padding: 10px 14px;
  border-radius: 14px;
  border-top-right-radius: 4px;
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
  color: #fff;
  background: var(--app-accent);
}

.msg-bubble.assistant {
  padding: 10px 14px;
  border-radius: 14px;
  border-top-left-radius: 4px;
  font-size: 14px;
  line-height: 1.7;
  color: var(--app-text);
  background: var(--app-surface);
  border: 1px solid var(--app-border);
}

/* 打字指示器 */
.typing {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 0;
}

.typing-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--app-text-muted);
  animation: typing-bounce 1.2s infinite ease-in-out;
}

.typing-dot:nth-child(2) {
  animation-delay: 0.15s;
}

.typing-dot:nth-child(3) {
  animation-delay: 0.3s;
}

@keyframes typing-bounce {
  0%,
  60%,
  100% {
    transform: translateY(0);
    opacity: 0.5;
  }
  30% {
    transform: translateY(-4px);
    opacity: 1;
  }
}

.typing-text {
  margin-left: 6px;
  font-size: 12px;
  color: var(--app-text-muted);
}

.msg-error {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--app-danger);
  font-size: 13px;
}

.msg-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.report-text {
  font-size: 14px;
  line-height: 1.75;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  color: var(--app-text);
}

/* 流式输出中的闪烁光标 */
.report-text.streaming::after {
  content: '▍';
  color: var(--app-accent);
  animation: caret-blink 1s step-start infinite;
}

@keyframes caret-blink {
  50% {
    opacity: 0;
  }
}

/* 执行详情折叠块 */
.detail-block {
  border-top: 1px dashed var(--app-border-strong);
  padding-top: 10px;
}

.detail-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: none;
  cursor: pointer;
  font-size: 12px;
  font-weight: 600;
  color: var(--app-text-muted);
  background: transparent;
  transition: color 0.15s ease;
}

.detail-toggle:hover {
  color: var(--app-accent);
}

.detail-toggle .el-icon {
  transition: transform 0.15s ease;
}

.detail-toggle.open .el-icon {
  transform: rotate(180deg);
}

.detail-body {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.detail-step {
  background: var(--app-bg);
  border: 1px solid var(--app-border);
  border-radius: 8px;
  padding: 10px 12px;
}

.detail-step-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.step-index {
  font-size: 11px;
  font-weight: 600;
  color: var(--app-text-muted);
  font-family: var(--app-font-mono);
}

.step-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--app-text);
}

.detail-step-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.step-action-chip {
  font-size: 11px;
  font-weight: 500;
  color: var(--app-warning);
  background: var(--app-warning-soft);
  border: 1px solid var(--app-warning-border);
  border-radius: 5px;
  padding: 2px 8px;
}

.step-output {
  font-size: 12px;
  color: var(--app-text-muted);
  font-family: var(--app-font-mono);
}

.step-result {
  margin-top: 8px;
  padding: 8px 10px;
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.6;
  font-family: var(--app-font-mono);
  max-height: 140px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}

/* ---------- Composer ---------- */
.composer-wrap {
  flex-shrink: 0;
  padding: 8px 20px 16px;
}

.composer {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  max-width: 820px;
  margin: 0 auto;
  padding: 8px 8px 8px 16px;
  border: 1px solid var(--app-border-strong);
  border-radius: 16px;
  background: var(--app-surface);
  box-shadow: var(--app-shadow-md);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.composer:focus-within {
  border-color: var(--app-accent);
  box-shadow: 0 0 0 3px var(--app-accent-soft);
}

.composer-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  font-family: inherit;
  font-size: 14px;
  line-height: 1.6;
  color: var(--app-text);
  max-height: 200px;
}

.composer-input::placeholder {
  color: var(--app-text-muted);
}

.send-btn {
  display: inline-grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  border: none;
  cursor: pointer;
  border-radius: 50%;
  color: #fff;
  background: var(--app-accent);
  transition: background 0.15s ease, opacity 0.15s ease;
}

.send-btn:disabled {
  cursor: not-allowed;
  opacity: 0.4;
}

.send-btn:not(:disabled):hover {
  background: var(--app-accent-dark);
}

.composer-hint {
  max-width: 820px;
  margin: 8px auto 0;
  text-align: center;
  font-size: 11px;
  color: var(--app-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---------- Responsive ---------- */
@media (max-width: 768px) {
  .mobile-menu-btn {
    display: inline-grid;
  }

  .message-stream {
    padding: 16px 12px 8px;
  }

  .agent-select {
    width: 150px;
  }

  .model-select {
    width: 140px;
  }
}
</style>
