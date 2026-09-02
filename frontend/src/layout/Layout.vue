<template>
  <div class="chat-layout">
    <!-- 移动端遮罩 -->
    <div v-if="mobileOpen" class="backdrop" @click="mobileOpen = false"></div>

    <!-- 左侧栏：新建聊天 + 历史聊天 -->
    <aside class="sidebar" :class="{ 'mobile-open': mobileOpen }">
      <div class="sidebar-head">
        <div class="brand">
          <div class="brand-mark">
            <el-icon :size="16"><Promotion /></el-icon>
          </div>
          <span class="brand-name">Mini Agent</span>
        </div>
        <button class="icon-btn" type="button" @click="mobileOpen = false" aria-label="收起">
          <el-icon :size="16"><Close /></el-icon>
        </button>
      </div>

      <div class="sidebar-body">
        <button class="new-chat-btn" type="button" @click="handleNewChat">
          <el-icon :size="16"><Plus /></el-icon>
          <span>新建聊天</span>
        </button>

        <!-- 历史会话搜索 -->
        <div class="search-box">
          <el-icon class="search-icon" :size="14"><Search /></el-icon>
          <input
            v-model="chat.searchQuery"
            class="search-input"
            type="text"
            placeholder="搜索历史对话"
          />
          <button
            v-if="chat.searchQuery"
            class="clear-btn"
            type="button"
            @click="chat.searchQuery = ''"
            aria-label="清空搜索"
          >
            <el-icon :size="12"><Close /></el-icon>
          </button>
        </div>

        <div class="history-area">
          <div v-if="chat.filteredConversations.length === 0" class="history-empty">
            <span v-if="chat.searchQuery">未找到相关对话</span>
            <span v-else>暂无历史对话</span>
          </div>

          <div
            v-for="conv in chat.filteredConversations"
            :key="conv.id"
            class="conv-item"
            :class="{ active: conv.id === chat.activeId }"
            @click="handleSwitch(conv.id)"
          >
            <el-icon class="conv-icon" :size="15"><ChatDotRound /></el-icon>
            <span class="conv-title">{{ conv.title }}</span>
            <div class="conv-actions" @click.stop>
              <button
                class="mini-btn"
                type="button"
                title="重命名"
                @click="startRename(conv)"
              >
                <el-icon :size="13"><EditPen /></el-icon>
              </button>
              <button
                class="mini-btn danger"
                type="button"
                title="删除"
                @click="handleDelete(conv)"
              >
                <el-icon :size="13"><Delete /></el-icon>
              </button>
            </div>
          </div>
        </div>
      </div>

      <div class="sidebar-foot">
        <div class="agent-status" :title="backendStatusText">
          <span class="pulse-dot" :class="{ offline: !chat.backendOnline }"></span>
          <span>{{ backendStatusText }}</span>
        </div>
        <div class="foot-actions">
          <button
            class="theme-btn"
            type="button"
            title="切换主题"
            @click="cycleTheme"
          >
            <el-icon :size="16">
              <Moon v-if="isDark" />
              <Sunny v-else />
            </el-icon>
          </button>
        </div>
      </div>
    </aside>

    <!-- 中间对话区 -->
    <div class="main">
      <router-view v-slot="{ Component }">
        <component :is="Component" @open-sidebar="mobileOpen = true" />
      </router-view>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ChatDotRound,
  Close,
  Delete,
  EditPen,
  Moon,
  Plus,
  Promotion,
  Search,
  Sunny
} from '@element-plus/icons-vue'
import { useChatStore } from '@/stores/chat'
import type { ChatConversation } from '@/types'

const chat = useChatStore()
const mobileOpen = ref(false)

const isDark = computed(() => chat.theme !== 'light')

const backendStatusText = computed(() =>
  chat.backendOnline ? 'Local Runtime · 在线' : 'Runtime 离线'
)

onMounted(() => {
  void chat.init()
  window.addEventListener('focus', handleWindowFocus)
})

onBeforeUnmount(() => {
  window.removeEventListener('focus', handleWindowFocus)
})

/** 页面重新获得焦点时，若 Agent 尚未加载（如后端后启动），自动重试 */
const handleWindowFocus = () => {
  void chat.refreshIfNeeded()
}

const handleNewChat = () => {
  chat.searchQuery = ''
  chat.newConversation()
  mobileOpen.value = false
}

const handleSwitch = (id: string) => {
  chat.switchConversation(id)
  mobileOpen.value = false
}

const handleDelete = async (conv: ChatConversation) => {
  try {
    await ElMessageBox.confirm(`确定删除「${conv.title}」吗？`, '删除对话', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await chat.deleteConversation(conv.id)
    ElMessage.success('已删除')
  } catch {
    /* 取消 */
  }
}

const startRename = async (conv: ChatConversation) => {
  try {
    const { value } = await ElMessageBox.prompt('请输入新的标题', '重命名对话', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      inputValue: conv.title,
      inputValidator: (v: string) => (v.trim() ? true : '标题不能为空')
    })
    await chat.renameConversation(conv.id, value)
    ElMessage.success('已重命名')
  } catch {
    /* 取消 */
  }
}

const cycleTheme = () => {
  const next = isDark.value ? 'light' : 'dark'
  chat.setTheme(next)
}
</script>

<style scoped>
.chat-layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--app-bg);
}

/* ---------- Sidebar ---------- */
.sidebar {
  width: 260px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  background: var(--app-sidebar-bg);
  color: var(--app-sidebar-text);
  border-right: 1px solid var(--app-border);
  z-index: 30;
}

.sidebar-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  flex-shrink: 0;
  padding: 0 16px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.brand-mark {
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  color: #fff;
  border-radius: 8px;
  background: linear-gradient(135deg, #10a37f, #0d9488);
}

.brand-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--app-text);
  white-space: nowrap;
}

.icon-btn {
  display: inline-grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: none;
  cursor: pointer;
  color: var(--app-text-muted);
  background: transparent;
  border-radius: 7px;
  transition: background 0.15s ease, color 0.15s ease;
}

.icon-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.sidebar-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 8px 12px 4px;
}

.new-chat-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  height: 44px;
  flex-shrink: 0;
  border: 1px solid var(--app-border-strong);
  border-radius: 10px;
  font-size: 14px;
  font-weight: 600;
  color: var(--app-text);
  background: var(--app-surface);
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.new-chat-btn:hover {
  background: var(--app-hover);
  border-color: var(--app-accent);
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  margin-top: 12px;
  flex-shrink: 0;
  padding: 0 8px 0 30px;
  border: 1px solid var(--app-border-strong);
  border-radius: 8px;
  background: var(--app-surface);
  transition: border-color 0.15s ease;
}

.search-box:focus-within {
  border-color: var(--app-accent);
}

.search-icon {
  position: absolute;
  left: 9px;
  color: var(--app-text-muted);
  pointer-events: none;
}

.search-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  font-size: 13px;
  color: var(--app-text);
}

.search-input::placeholder {
  color: var(--app-text-muted);
}

.clear-btn {
  display: inline-grid;
  place-items: center;
  width: 20px;
  height: 20px;
  border: none;
  cursor: pointer;
  color: var(--app-text-muted);
  background: transparent;
  border-radius: 50%;
}

.clear-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.history-area {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  margin-top: 10px;
  padding-right: 2px;
}

.history-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 0;
  font-size: 12px;
  color: var(--app-text-muted);
}

.conv-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  margin: 2px 0;
  padding: 0 10px;
  border-radius: 8px;
  cursor: pointer;
  color: var(--app-text-secondary);
  transition: background 0.15s ease, color 0.15s ease;
}

.conv-item:hover {
  background: var(--app-hover);
}

.conv-item.active {
  background: var(--app-accent-soft);
  color: var(--app-text);
  font-weight: 600;
}

.conv-icon {
  flex-shrink: 0;
  color: var(--app-text-muted);
}

.conv-item.active .conv-icon {
  color: var(--app-accent);
}

.conv-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
}

.conv-actions {
  display: none;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}

.conv-item:hover .conv-actions,
.conv-item.active .conv-actions {
  display: flex;
}

.mini-btn {
  display: inline-grid;
  place-items: center;
  width: 24px;
  height: 24px;
  border: none;
  cursor: pointer;
  color: var(--app-text-muted);
  background: transparent;
  border-radius: 6px;
  transition: color 0.15s ease, background 0.15s ease;
}

.mini-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.mini-btn.danger:hover {
  color: var(--app-danger);
  background: var(--app-danger-soft);
}

/* ---------- Sidebar footer ---------- */
.sidebar-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 52px;
  flex-shrink: 0;
  padding: 10px 14px;
  border-top: 1px solid var(--app-border);
}

.agent-status {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  font-size: 12px;
  color: var(--app-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.pulse-dot {
  width: 7px;
  height: 7px;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--app-success);
  box-shadow: 0 0 0 0 rgba(52, 211, 153, 0.5);
  animation: pulse 2s infinite;
}

.pulse-dot.offline {
  background: var(--app-danger);
  animation: none;
}

@keyframes pulse {
  0% {
    box-shadow: 0 0 0 0 rgba(52, 211, 153, 0.45);
  }
  70% {
    box-shadow: 0 0 0 6px rgba(52, 211, 153, 0);
  }
  100% {
    box-shadow: 0 0 0 0 rgba(52, 211, 153, 0);
  }
}

.theme-btn {
  display: inline-grid;
  place-items: center;
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  border: none;
  cursor: pointer;
  color: var(--app-text-muted);
  background: transparent;
  border-radius: 7px;
  transition: color 0.15s ease, background 0.15s ease;
}

.theme-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

/* ---------- Main area ---------- */
.main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--app-bg);
}

/* ---------- Responsive ---------- */
.backdrop {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.45);
  z-index: 20;
}

.sidebar-head .icon-btn {
  display: none;
}

@media (max-width: 768px) {
  .sidebar {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    transform: translateX(-100%);
    transition: transform 0.22s ease;
    box-shadow: 12px 0 32px rgba(15, 23, 42, 0.25);
    width: 280px;
  }

  .sidebar.mobile-open {
    transform: translateX(0);
  }

  .sidebar-head .icon-btn {
    display: inline-grid;
  }
}
</style>
