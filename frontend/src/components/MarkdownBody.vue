<template>
  <div class="md-body" :class="{ streaming }" v-html="html" @click="handleClick"></div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { renderMarkdown } from '@/utils/markdown'

const props = withDefaults(defineProps<{ content: string; streaming?: boolean }>(), {
  streaming: false
})

const html = ref('')
let frame = 0
let timer = 0

/**
 * 流式输出时节流到 ~60ms 一次，非流式（历史消息/生成完成）走 rAF 立即渲染。
 */
function scheduleRender(): void {
  if (props.streaming) {
    if (timer) return
    timer = window.setTimeout(() => {
      timer = 0
      html.value = renderMarkdown(props.content)
    }, 60)
    return
  }
  if (frame) return
  frame = requestAnimationFrame(() => {
    frame = 0
    html.value = renderMarkdown(props.content)
  })
}

watch(() => [props.content, props.streaming], scheduleRender, { immediate: true })

onBeforeUnmount(() => {
  if (frame) cancelAnimationFrame(frame)
  if (timer) window.clearTimeout(timer)
})

/** 代码块复制（事件委托，v-html 重建后依然生效）。 */
async function handleClick(event: MouseEvent): Promise<void> {
  const target = event.target as HTMLElement | null
  const button = target?.closest('.code-copy') as HTMLButtonElement | null
  if (!button) return

  const code = button.closest('.code-block')?.querySelector('pre code')?.textContent ?? ''
  try {
    await navigator.clipboard.writeText(code)
    button.textContent = '已复制'
    button.classList.add('copied')
    window.setTimeout(() => {
      button.textContent = '复制'
      button.classList.remove('copied')
    }, 1600)
  } catch {
    /* 剪贴板不可用（非安全上下文）时静默失败 */
  }
}
</script>

<style scoped>
.streaming > :last-child::after {
  content: '▍';
  margin-left: 1px;
  color: var(--app-text-muted);
  animation: caret-blink 1s step-start infinite;
}

@keyframes caret-blink {
  50% {
    opacity: 0;
  }
}
</style>
