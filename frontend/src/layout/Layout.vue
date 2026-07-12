<template>
  <div class="layout-container">
    <aside class="sidebar">
      <div class="sidebar-header">
        <h2>Mini Agent</h2>
      </div>
      <el-menu
        :default-active="activeMenu"
        class="sidebar-menu"
        router
        background-color="#252f3e"
        text-color="#bfcbd9"
        active-text-color="#409eff"
      >
        <el-menu-item index="/dashboard">
          <el-icon><DataAnalysis /></el-icon>
          <span>Dashboard</span>
        </el-menu-item>
        <el-menu-item index="/runtime">
          <el-icon><Platform /></el-icon>
          <span>Runtime</span>
        </el-menu-item>
        <el-menu-item index="/planner">
          <el-icon><List /></el-icon>
          <span>Planner</span>
        </el-menu-item>
        <el-menu-item index="/memory">
          <el-icon><Monitor /></el-icon>
          <span>Memory</span>
        </el-menu-item>
        <el-menu-item index="/tool">
          <el-icon><Tools /></el-icon>
          <span>Tool</span>
        </el-menu-item>
        <el-menu-item index="/model">
          <el-icon><Cpu /></el-icon>
          <span>Model</span>
        </el-menu-item>
        <el-menu-item index="/workflow">
          <el-icon><Connection /></el-icon>
          <span>Workflow</span>
        </el-menu-item>
        <el-menu-item index="/mcp">
          <el-icon><Link /></el-icon>
          <span>MCP</span>
        </el-menu-item>
        <el-menu-item index="/trace">
          <el-icon><View /></el-icon>
          <span>Trace</span>
        </el-menu-item>
        <el-menu-item index="/settings">
          <el-icon><Setting /></el-icon>
          <span>Settings</span>
        </el-menu-item>
      </el-menu>
    </aside>
    <div class="main-content">
      <header class="header">
        <div class="header-title">
          <h1>{{ currentPageTitle }}</h1>
        </div>
        <div class="header-actions">
          <span class="status-badge running">Running</span>
        </div>
      </header>
      <main class="content-wrapper">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import {
  DataAnalysis,
  Platform,
  List,
  Monitor,
  Tools,
  Cpu,
  Connection,
  Link,
  View,
  Setting
} from '@element-plus/icons-vue'

const route = useRoute()

const activeMenu = computed(() => route.path)

const pageTitleMap: Record<string, string> = {
  '/dashboard': 'Dashboard',
  '/runtime': 'Runtime',
  '/planner': 'Planner',
  '/memory': 'Memory',
  '/tool': 'Tool',
  '/model': 'Model',
  '/workflow': 'Workflow',
  '/mcp': 'MCP',
  '/trace': 'Trace',
  '/settings': 'Settings'
}

const currentPageTitle = computed(() => pageTitleMap[route.path] || 'Dashboard')
</script>

<style scoped>
.layout-container {
  display: flex;
  height: 100vh;
  background-color: #f0f2f5;
}

.sidebar {
  width: 220px;
  background-color: #252f3e;
  color: #bfcbd9;
  display: flex;
  flex-direction: column;
}

.sidebar-header {
  padding: 20px;
  border-bottom: 1px solid #1a1f2e;
}

.sidebar-header h2 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #fff;
}

.sidebar-menu {
  flex: 1;
  border-right: none;
}

.main-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.header {
  height: 60px;
  background-color: #fff;
  border-bottom: 1px solid #e6e6e6;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
}

.header-title h1 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.status-badge {
  padding: 4px 12px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
}

.status-badge.running {
  background-color: #f0f9eb;
  color: #67c23a;
}

.content-wrapper {
  flex: 1;
  padding: 20px;
  overflow-y: auto;
}
</style>