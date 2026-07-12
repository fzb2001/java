<template>
  <div class="dashboard-container">
    <el-card class="info-card">
      <div class="project-header">
        <h2 class="project-name">Mini Agent Runtime</h2>
      </div>
      <div class="info-grid">
        <div class="info-item">
          <span class="info-label">Version</span>
          <span class="info-value">0.1</span>
        </div>
        <div class="info-item">
          <span class="info-label">Backend</span>
          <span class="info-value">Spring Boot 3</span>
        </div>
        <div class="info-item">
          <span class="info-label">Frontend</span>
          <span class="info-value">Vue3</span>
        </div>
        <div class="info-item">
          <span class="info-label">Database</span>
          <span class="info-value">MySQL</span>
        </div>
        <div class="info-item">
          <span class="info-label">Status</span>
          <span class="info-value running">Running</span>
        </div>
      </div>
    </el-card>

    <el-card class="test-card">
      <div class="test-section">
        <h3 class="test-title">Backend Connection Test</h3>
        <el-button
          type="primary"
          @click="testConnection"
          :loading="loading"
        >
          测试后端连接
        </el-button>
        <div v-if="connectionStatus" class="connection-result">
          <el-alert
            :type="connectionSuccess ? 'success' : 'error'"
            :title="connectionSuccess ? 'Backend Connected' : 'Connection Failed'"
            show-icon
          />
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ping } from '@/api'
import type { ApiResponse } from '@/types'

const loading = ref(false)
const connectionStatus = ref(false)
const connectionSuccess = ref(false)

const testConnection = async () => {
  loading.value = true
  connectionStatus.value = false

  try {
    const response = await ping()
    const data = response.data as ApiResponse<string>
    if (data.code === 0 && data.data === 'pong') {
      connectionSuccess.value = true
    } else {
      connectionSuccess.value = false
    }
  } catch {
    connectionSuccess.value = false
  } finally {
    loading.value = false
    connectionStatus.value = true
  }
}
</script>

<style scoped>
.dashboard-container {
  max-width: 800px;
}

.info-card {
  margin-bottom: 20px;
}

.project-header {
  margin-bottom: 20px;
}

.project-name {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
  margin: 0;
}

.info-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 16px;
}

.info-item {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.info-label {
  font-size: 14px;
  color: #909399;
}

.info-value {
  font-size: 18px;
  font-weight: 500;
  color: #303133;
}

.info-value.running {
  color: #67c23a;
}

.test-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.test-title {
  font-size: 16px;
  font-weight: 500;
  color: #303133;
  margin: 0;
}

.test-section {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.connection-result {
  margin-top: 8px;
}
</style>