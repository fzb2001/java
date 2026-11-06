<template>
  <div class="msg" :class="msg.role">
    <div v-if="isAssistant" class="avatar">
      <BrandMark :size="17" />
    </div>

    <div class="msg-main">
      <!-- 用户消息：右侧灰底气泡 -->
      <div v-if="isUser" class="user-bubble">{{ msg.content }}</div>

      <!-- 助手消息：无气泡，直接铺在背景上 -->
      <template v-else>
        <div v-if="msg.status === 'pending' && !msg.content" class="typing">
          <span class="typing-dot"></span>
          <span class="typing-dot"></span>
          <span class="typing-dot"></span>
          <span class="typing-text">正在生成</span>
        </div>

        <template v-else>
          <MarkdownBody :content="msg.content" :streaming="msg.status === 'pending'" />

          <p v-if="msg.stopped" class="stopped-note">已停止生成</p>

          <div
            v-if="msg.status === 'error' && msg.errorMessage && msg.content !== msg.errorMessage"
            class="msg-error"
          >
            <el-icon :size="14"><WarningFilled /></el-icon>
            <span>{{ msg.errorMessage }}</span>
          </div>

          <div v-if="msg.steps && msg.steps.length" class="detail-block">
            <button
              class="detail-toggle"
              type="button"
              :class="{ open: detailOpen }"
              @click="detailOpen = !detailOpen"
            >
              <span>执行详情（{{ doneCount }}/{{ msg.steps.length }}）</span>
              <el-icon :size="14"><ArrowDown /></el-icon>
            </button>

            <div v-if="detailOpen" class="detail-body">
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
                <pre v-if="step.result !== undefined && step.result !== null" class="step-result">{{
                  formatValue(step.result)
                }}</pre>
              </div>
            </div>
          </div>
        </template>
      </template>

      <!-- 悬停操作条 -->
      <div v-if="msg.content" class="msg-actions" :class="{ 'is-user': isUser }">
        <button
          class="action-btn"
          type="button"
          :title="copied ? '已复制' : '复制'"
          @click="copyMessage"
        >
          <el-icon :size="15">
            <Check v-if="copied" />
            <CopyDocument v-else />
          </el-icon>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { ArrowDown, Check, CopyDocument, WarningFilled } from '@element-plus/icons-vue'
import BrandMark from './BrandMark.vue'
import MarkdownBody from './MarkdownBody.vue'
import type { ChatMessage } from '@/types'

const props = defineProps<{ msg: ChatMessage }>()

const isUser = computed(() => props.msg.role === 'user')
const isAssistant = computed(() => props.msg.role === 'assistant')
const detailOpen = ref(false)
const copied = ref(false)
let copyTimer = 0

const doneCount = computed(
  () =>
    (props.msg.steps || []).filter((s) => s.status === 'SUCCESS' || s.status === 'FINISHED').length
)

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
  })[s || ''] || 'info'

const formatValue = (value: unknown): string => {
  if (typeof value === 'string') return value
  return JSON.stringify(value, null, 2)
}

async function copyMessage(): Promise<void> {
  try {
    await navigator.clipboard.writeText(props.msg.content)
    copied.value = true
    window.clearTimeout(copyTimer)
    copyTimer = window.setTimeout(() => {
      copied.value = false
    }, 1600)
  } catch {
    /* 剪贴板不可用时静默失败 */
  }
}

onBeforeUnmount(() => window.clearTimeout(copyTimer))
</script>

<style scoped>
.msg {
  display: flex;
  gap: 14px;
  padding: 12px 0;
}

.msg.user {
  justify-content: flex-end;
}

.msg.assistant {
  align-items: flex-start;
}

/* ---------- Avatar ---------- */
.avatar {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  margin-top: 2px;
  border-radius: 50%;
  border: 1px solid var(--app-border);
  background: var(--app-surface);
  color: var(--app-text);
}

/* ---------- Main column ---------- */
.msg-main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.msg.user .msg-main {
  align-items: flex-end;
  max-width: 75%;
}

.msg.assistant .msg-main {
  flex: 1;
}

/* ---------- User bubble ---------- */
.user-bubble {
  padding: 10px 16px;
  border-radius: 20px;
  border-bottom-right-radius: 6px;
  background: var(--app-user-bubble);
  color: var(--app-text);
  font-size: 16px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

/* ---------- Typing indicator ---------- */
.typing {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 6px 0;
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
  font-size: 13px;
  color: var(--app-text-muted);
}

/* ---------- Notes / errors ---------- */
.stopped-note {
  font-size: 12px;
  color: var(--app-text-muted);
}

.msg-error {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  color: var(--app-danger);
}

/* ---------- Actions ---------- */
.msg-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.15s ease;
}

.msg:hover .msg-actions,
.msg:focus-within .msg-actions {
  opacity: 1;
}

@media (hover: none) {
  .msg-actions {
    opacity: 1;
  }
}

.action-btn {
  display: inline-grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border: none;
  cursor: pointer;
  border-radius: 7px;
  color: var(--app-text-muted);
  background: transparent;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.action-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

/* ---------- Execution details ---------- */
.detail-block {
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px dashed var(--app-border);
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
  color: var(--app-text);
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
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: 10px;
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
  background: var(--app-bg);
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
</style>
