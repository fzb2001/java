<template>
  <div class="composer-wrap">
    <div class="composer">
      <textarea
        ref="inputRef"
        v-model="draft"
        class="composer-input"
        rows="1"
        placeholder="给 Mini Agent 发送消息"
        @keydown="onKeydown"
        @input="autoResize"
      />

      <div class="composer-toolbar">
        <el-select
          v-model="chat.selectedModel"
          class="model-select"
          value-key="name"
          placeholder="选择模型"
          :loading="modelLoading"
        >
          <el-option v-for="m in chat.llmModels" :key="m.name" :label="m.label" :value="m" />
        </el-select>

        <button
          v-if="chat.isStreaming"
          class="send-btn stop"
          type="button"
          title="停止生成"
          @click="chat.stopStreaming()"
        >
          <span class="stop-square"></span>
        </button>
        <button
          v-else
          class="send-btn"
          type="button"
          :disabled="!canSend"
          title="发送"
          @click="send"
        >
          <el-icon :size="16"><ArrowUpBold /></el-icon>
        </button>
      </div>
    </div>

    <p class="disclaimer">Mini Agent 可能会犯错，请核查重要信息。</p>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowUpBold } from '@element-plus/icons-vue'
import { useChatStore } from '@/stores/chat'

const emit = defineEmits<{ (e: 'send', text: string): void }>()

const chat = useChatStore()
const draft = ref('')
const inputRef = ref<HTMLTextAreaElement | null>(null)

const modelLoading = computed(() => chat.llmModels.length === 0 && !chat.backendOnline)
const canSend = computed(
  () => draft.value.trim().length > 0 && !!chat.selectedModel && !chat.isStreaming
)

function autoResize(): void {
  const el = inputRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 200) + 'px'
}

function resetComposer(): void {
  draft.value = ''
  const el = inputRef.value
  if (el) el.style.height = 'auto'
}

function send(): void {
  if (!canSend.value) return
  const text = draft.value.trim()
  resetComposer()
  emit('send', text)
  focus()
}

function focus(): void {
  inputRef.value?.focus()
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    send()
  } else if ((event.ctrlKey || event.metaKey) && event.key === 'Enter') {
    event.preventDefault()
    send()
  }
}

defineExpose({ focus })
</script>

<style scoped>
.composer-wrap {
  flex-shrink: 0;
  padding: 10px 24px 18px;
  background: linear-gradient(to bottom, transparent, var(--app-bg) 22%);
}

.composer {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-width: 768px;
  margin: 0 auto;
  padding: 12px 12px 10px 18px;
  border: 1px solid var(--app-border-strong);
  border-radius: var(--app-radius-lg);
  background: var(--app-surface);
  box-shadow: var(--app-shadow-md);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.composer:focus-within {
  border-color: var(--app-text-muted);
  box-shadow: var(--app-shadow-lg);
}

.composer-input {
  width: 100%;
  min-height: 26px;
  max-height: 200px;
  padding: 2px 2px 0;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  font-family: inherit;
  font-size: 16px;
  line-height: 1.55;
  color: var(--app-text);
}

.composer-input::placeholder {
  color: var(--app-text-muted);
}

.composer-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.model-select {
  width: 172px;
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
  color: var(--app-accent-contrast);
  background: var(--app-accent);
  transition: opacity 0.15s ease, background-color 0.15s ease;
}

.send-btn:disabled {
  cursor: not-allowed;
  opacity: 0.25;
}

.send-btn:not(:disabled):hover {
  opacity: 0.85;
}

.send-btn.stop {
  background: var(--app-accent);
}

.stop-square {
  width: 11px;
  height: 11px;
  border-radius: 2px;
  background: var(--app-accent-contrast);
}

.disclaimer {
  max-width: 768px;
  margin: 8px auto 0;
  text-align: center;
  font-size: 11px;
  line-height: 1.5;
  color: var(--app-text-muted);
}

@media (max-width: 768px) {
  .composer-wrap {
    padding: 8px 12px 12px;
  }

  .composer {
    padding: 10px 10px 8px 14px;
  }
}
</style>
