<template>
  <div class="chat-view">
    <!-- 顶栏：与 ChatGPT 一致，弱化到几乎没有存在感 -->
    <header class="topbar">
      <button class="icon-btn" type="button" title="切换侧栏" @click="$emit('toggle-sidebar')">
        <el-icon :size="18"><Menu /></el-icon>
      </button>

      <el-select
        v-if="chat.agents.length > 0"
        v-model="chat.selectedAgentId"
        class="agent-select"
        placeholder="选择 Agent"
        :loading="agentLoading"
      >
        <el-option v-for="agent in chat.agents" :key="agent.id" :label="agent.name" :value="agent.id" />
      </el-select>

      <div class="topbar-spacer"></div>
    </header>

    <!-- 消息流 -->
    <div ref="scrollRef" class="message-stream" @scroll="onScroll">
      <div ref="contentRef" class="stream-content">
        <div v-if="chat.messages.length === 0" class="empty-state">
          <BrandMark :size="36" class="empty-mark" />
          <h1 class="empty-title">有什么可以帮你？</h1>
          <SuggestionCards :items="suggestions" @pick="useSuggestion" />
        </div>

        <div v-else class="messages">
          <ChatMessage v-for="msg in chat.messages" :key="msg.id" :msg="msg" />
        </div>
      </div>
    </div>

    <!-- 回到底部 -->
    <transition name="fade">
      <button
        v-if="showScrollBtn"
        class="scroll-bottom"
        type="button"
        title="回到底部"
        @click="scrollToBottom(true)"
      >
        <el-icon :size="16"><ArrowDown /></el-icon>
      </button>
    </transition>

    <!-- 输入区 -->
    <ChatComposer ref="composerRef" @send="handleSend" />
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowDown, Menu } from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import ChatMessage from '@/components/ChatMessage.vue'
import ChatComposer from '@/components/ChatComposer.vue'
import SuggestionCards from '@/components/SuggestionCards.vue'
import { useChatStore } from '@/stores/chat'
import type { SuggestionItem } from '@/types'

defineEmits<{ (e: 'toggle-sidebar'): void }>()

const chat = useChatStore()
const scrollRef = ref<HTMLElement | null>(null)
const contentRef = ref<HTMLElement | null>(null)
const composerRef = ref<InstanceType<typeof ChatComposer> | null>(null)

const nearBottom = ref(true)
const showScrollBtn = ref(false)
let frame = 0
let resizeObserver: ResizeObserver | null = null

const agentLoading = computed(() => chat.agents.length === 0 && !chat.backendOnline)

const suggestions: SuggestionItem[] = [
  {
    title: '分析服务器 CPU 异常',
    sub: '定位高负载来源并生成报告',
    prompt: '分析服务器 CPU 异常，生成报告'
  },
  {
    title: '检查订单流程',
    sub: '找出执行失败的原因',
    prompt: '检查订单流程，找出执行失败的原因'
  },
  {
    title: '汇总本周运维工单',
    sub: '输出结论与后续建议',
    prompt: '汇总本周运维工单并输出结论'
  },
  {
    title: '查询设备状态',
    sub: '按类型统计在线设备',
    prompt: '查询当前所有设备的状态，并按类型汇总'
  }
]

function onScroll(): void {
  const el = scrollRef.value
  if (!el) return
  const distance = el.scrollHeight - el.scrollTop - el.clientHeight
  nearBottom.value = distance < 80
  showScrollBtn.value = distance > 160
}

/** 合并同一帧内的多次滚动，避免流式输出时抖动。 */
function scrollToBottom(force = false): void {
  if (!force && !nearBottom.value) return
  if (frame) return
  frame = requestAnimationFrame(() => {
    frame = 0
    const el = scrollRef.value
    if (!el) return
    el.scrollTop = el.scrollHeight
    nearBottom.value = true
    showScrollBtn.value = false
  })
}

async function handleSend(text: string): Promise<void> {
  nearBottom.value = true
  await chat.sendMessage(text)
  scrollToBottom(true)
}

function useSuggestion(prompt: string): void {
  nearBottom.value = true
  void chat.sendMessage(prompt)
}

watch(
  () => chat.messages.length,
  () => scrollToBottom(true)
)

watch(
  () => chat.messages[chat.messages.length - 1]?.content,
  () => scrollToBottom()
)

watch(
  () => chat.activeId,
  async () => {
    await nextTick()
    scrollToBottom(true)
    composerRef.value?.focus()
  }
)

onMounted(() => {
  composerRef.value?.focus()
  scrollToBottom(true)
  // Markdown 是异步渲染的：内容高度变化时（首次渲染、图片加载等）保持贴底
  if (contentRef.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      if (nearBottom.value) scrollToBottom(true)
    })
    resizeObserver.observe(contentRef.value)
  }
})

onBeforeUnmount(() => {
  if (frame) cancelAnimationFrame(frame)
  resizeObserver?.disconnect()
})
</script>

<style scoped>
.chat-view {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-width: 0;
  background: var(--app-bg);
}

/* ---------- Topbar ---------- */
.topbar {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 54px;
  flex-shrink: 0;
  padding: 0 14px;
  background: var(--app-bg);
}

.icon-btn {
  display: inline-grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  border: none;
  cursor: pointer;
  color: var(--app-text-secondary);
  background: transparent;
  border-radius: 8px;
  transition: color 0.15s ease, background-color 0.15s ease;
}

.icon-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.agent-select {
  width: 168px;
}

.topbar-spacer {
  flex: 1;
}

/* ---------- Message stream ---------- */
.message-stream {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
  padding: 8px 24px 8px;
}

.stream-content {
  display: flex;
  flex-direction: column;
  flex: 1 0 auto;
  width: 100%;
}

.empty-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 20px 20px 8vh;
  text-align: center;
}

.empty-mark {
  color: var(--app-text);
}

.empty-title {
  margin-top: 20px;
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--app-text);
}

.messages {
  width: 100%;
  max-width: 768px;
  margin: 0 auto;
}

/* ---------- Scroll to bottom ---------- */
.scroll-bottom {
  position: absolute;
  left: 50%;
  bottom: 132px;
  transform: translateX(-50%);
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 1px solid var(--app-border);
  border-radius: 50%;
  background: var(--app-surface);
  color: var(--app-text);
  cursor: pointer;
  box-shadow: var(--app-shadow-md);
  transition: background-color 0.15s ease;
}

.scroll-bottom:hover {
  background: var(--app-hover);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.15s ease, transform 0.15s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
  transform: translate(-50%, 6px);
}

/* ---------- Responsive ---------- */
@media (max-width: 768px) {
  .message-stream {
    padding: 8px 14px 4px;
  }

  .empty-title {
    font-size: 24px;
  }

  .agent-select {
    width: 150px;
  }

  .scroll-bottom {
    bottom: 118px;
  }
}
</style>
