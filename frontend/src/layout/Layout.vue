<template>
  <div class="chat-layout">
    <!-- 移动端遮罩 -->
    <div v-if="mobileOpen" class="backdrop" @click="mobileOpen = false"></div>

    <!-- 左侧栏 -->
    <aside
      class="sidebar"
      :class="{ 'mobile-open': mobileOpen, collapsed }"
      :inert="collapsed && !mobileOpen"
    >
      <div class="sidebar-head">
        <div class="brand">
          <BrandMark :size="20" />
          <span class="brand-name">Mini Agent</span>
        </div>
        <button class="icon-btn collapse-btn" type="button" title="收起侧栏" @click="toggleCollapsed">
          <el-icon :size="17"><Fold /></el-icon>
        </button>
        <button class="icon-btn close-btn" type="button" title="关闭" @click="mobileOpen = false">
          <el-icon :size="17"><Close /></el-icon>
        </button>
      </div>

      <div class="sidebar-body">
        <button class="new-chat-btn" type="button" @click="handleNewChat">
          <el-icon :size="16"><EditPen /></el-icon>
          <span>新建聊天</span>
        </button>

        <!-- 历史会话搜索 -->
        <div class="search-box">
          <el-icon class="search-icon" :size="14"><Search /></el-icon>
          <input
            v-model="chat.searchQuery"
            class="search-input"
            type="text"
            placeholder="搜索聊天"
          />
          <button
            v-if="chat.searchQuery"
            class="clear-btn"
            type="button"
            aria-label="清空搜索"
            @click="chat.searchQuery = ''"
          >
            <el-icon :size="12"><Close /></el-icon>
          </button>
        </div>

        <div class="history-area">
          <div v-if="chat.conversationGroups.length === 0" class="history-empty">
            <span v-if="chat.searchQuery">未找到相关对话</span>
            <span v-else>暂无历史对话</span>
          </div>

          <div v-for="group in chat.conversationGroups" :key="group.label" class="conv-group">
            <div class="group-label">{{ group.label }}</div>

            <div
              v-for="conv in group.items"
              :key="conv.id"
              class="conv-item"
              :class="{ active: conv.id === chat.activeId }"
              @click="handleSwitch(conv.id)"
            >
              <span class="conv-title">{{ conv.title }}</span>

              <el-dropdown
                trigger="click"
                placement="bottom-end"
                @command="handleCommand($event, conv)"
                @click.stop
              >
                <button class="conv-more" type="button" title="更多" @click.stop>
                  <el-icon :size="15"><MoreFilled /></el-icon>
                </button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="rename">重命名</el-dropdown-item>
                    <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </div>
        </div>
      </div>

      <div class="sidebar-foot">
        <el-dropdown trigger="click" placement="top-start" @command="onThemeCommand">
          <button class="foot-btn" type="button" title="切换主题">
            <el-icon :size="15">
              <Moon v-if="isDark" />
              <Sunny v-else />
            </el-icon>
            <span>{{ themeLabel }}</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="light">浅色</el-dropdown-item>
              <el-dropdown-item command="dark">深色</el-dropdown-item>
              <el-dropdown-item command="system">跟随系统</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <div class="agent-status" :title="backendStatusText">
          <span class="pulse-dot" :class="{ offline: !chat.backendOnline }"></span>
          <span class="status-text">{{ chat.backendOnline ? '在线' : '离线' }}</span>
        </div>
      </div>
    </aside>

    <!-- 中间对话区 -->
    <div class="main">
      <router-view v-slot="{ Component }">
        <component :is="Component" @toggle-sidebar="onToggleSidebar" />
      </router-view>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Close,
  EditPen,
  Fold,
  Moon,
  MoreFilled,
  Search,
  Sunny
} from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { useChatStore, type ThemeMode } from '@/stores/chat'
import type { ChatConversation } from '@/types'

const COLLAPSE_KEY = 'agent.sidebar.collapsed'

const chat = useChatStore()
const mobileOpen = ref(false)
const collapsed = ref(localStorage.getItem(COLLAPSE_KEY) === '1')

const isDark = computed(() => chat.resolvedTheme === 'dark')

const themeLabel = computed(() => {
  if (chat.theme === 'system') return '跟随系统'
  return chat.theme === 'dark' ? '深色' : '浅色'
})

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

const isMobileView = () => window.matchMedia('(max-width: 768px)').matches

/** 桌面端折叠 / 移动端打开抽屉 */
const onToggleSidebar = () => {
  if (isMobileView()) mobileOpen.value = true
  else toggleCollapsed()
}

const toggleCollapsed = () => {
  collapsed.value = !collapsed.value
  localStorage.setItem(COLLAPSE_KEY, collapsed.value ? '1' : '0')
}

const handleNewChat = () => {
  chat.searchQuery = ''
  chat.newConversation()
  mobileOpen.value = false
}

const handleSwitch = (id: string) => {
  void chat.switchConversation(id)
  mobileOpen.value = false
}

const handleCommand = (command: string | number | object, conv: ChatConversation) => {
  if (command === 'rename') void startRename(conv)
  else if (command === 'delete') void handleDelete(conv)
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

const onThemeCommand = (command: string | number | object) => {
  if (command === 'light' || command === 'dark' || command === 'system') {
    chat.setTheme(command as ThemeMode)
  }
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
  display: flex;
  flex-direction: column;
  width: 260px;
  flex-shrink: 0;
  overflow: hidden;
  background: var(--app-sidebar-bg);
  border-right: 1px solid var(--app-border);
  transition: width 0.2s ease, border-color 0.2s ease;
  z-index: 30;
}

.sidebar.collapsed {
  width: 0;
  border-right-width: 0;
}

.sidebar-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  height: 54px;
  flex-shrink: 0;
  padding: 0 10px 0 16px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  color: var(--app-text);
}

.brand-name {
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
}

.icon-btn {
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
  transition: background-color 0.15s ease, color 0.15s ease;
}

.icon-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.close-btn {
  display: none;
}

.sidebar-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 4px 10px;
}

.new-chat-btn {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  height: 40px;
  flex-shrink: 0;
  padding: 0 10px;
  border: none;
  border-radius: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--app-text);
  background: transparent;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.new-chat-btn:hover {
  background: var(--app-hover);
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  margin-top: 8px;
  flex-shrink: 0;
  padding: 0 8px 0 32px;
  border: 1px solid var(--app-border);
  border-radius: 10px;
  background: var(--app-surface);
  transition: border-color 0.15s ease;
}

.search-box:focus-within {
  border-color: var(--app-border-strong);
}

.search-icon {
  position: absolute;
  left: 10px;
  color: var(--app-text-muted);
  pointer-events: none;
}

.search-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  font-family: inherit;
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
  margin-top: 4px;
  padding-bottom: 8px;
}

.history-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 28px 0;
  font-size: 12px;
  color: var(--app-text-muted);
}

.group-label {
  padding: 14px 10px 6px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: var(--app-text-muted);
}

.conv-item {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 6px 0 10px;
  border-radius: 8px;
  cursor: pointer;
  color: var(--app-text-secondary);
  transition: background-color 0.12s ease, color 0.12s ease;
}

.conv-item:hover {
  background: var(--app-hover);
}

.conv-item.active {
  background: var(--app-hover-strong);
  color: var(--app-text);
}

.conv-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
}

.conv-more {
  display: inline-grid;
  place-items: center;
  width: 24px;
  height: 24px;
  flex-shrink: 0;
  border: none;
  cursor: pointer;
  opacity: 0;
  color: var(--app-text-muted);
  background: transparent;
  border-radius: 6px;
  transition: opacity 0.12s ease, background-color 0.12s ease, color 0.12s ease;
}

.conv-item:hover .conv-more,
.conv-item.active .conv-more {
  opacity: 1;
}

.conv-more:hover {
  color: var(--app-text);
  background: var(--app-hover-strong);
}

@media (hover: none) {
  .conv-more {
    opacity: 1;
  }
}

/* ---------- Sidebar footer ---------- */
.sidebar-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 52px;
  flex-shrink: 0;
  padding: 8px 12px;
  border-top: 1px solid var(--app-border);
}

.foot-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border: none;
  border-radius: 8px;
  cursor: pointer;
  font-family: inherit;
  font-size: 12px;
  color: var(--app-text-secondary);
  background: transparent;
  white-space: nowrap;
  transition: background-color 0.12s ease, color 0.12s ease;
}

.foot-btn:hover {
  color: var(--app-text);
  background: var(--app-hover);
}

.agent-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  padding-right: 4px;
  font-size: 12px;
  color: var(--app-text-muted);
  white-space: nowrap;
}

.status-text {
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

@media (max-width: 768px) {
  .sidebar {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    width: 280px;
    transform: translateX(-100%);
    transition: transform 0.22s ease;
    box-shadow: 12px 0 32px rgba(15, 23, 42, 0.25);
  }

  .sidebar.collapsed {
    width: 280px;
  }

  .sidebar.mobile-open {
    transform: translateX(0);
  }

  .collapse-btn {
    display: none;
  }

  .close-btn {
    display: inline-grid;
  }
}
</style>
