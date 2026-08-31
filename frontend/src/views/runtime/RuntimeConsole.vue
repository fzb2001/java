<template>
  <div class="runtime-container">
    <el-row :gutter="20">
      <!-- 左侧：执行配置 -->
      <el-col :span="10">
        <el-card shadow="never" class="config-card">
          <template #header>
            <span class="card-title">执行配置</span>
          </template>

          <el-form label-position="top">
            <el-form-item label="Agent">
              <div class="agent-select-row">
                <el-select
                  v-model="selectedAgentId"
                  placeholder="选择要执行的 Agent"
                  style="flex: 1"
                  :loading="agentLoading"
                >
                  <el-option
                    v-for="agent in agents"
                    :key="agent.id"
                    :label="agent.name"
                    :value="agent.id"
                  >
                    <span>{{ agent.name }}</span>
                    <span class="agent-desc">{{ agent.description }}</span>
                  </el-option>
                </el-select>
                <el-button
                  v-if="agents.length === 0"
                  type="primary"
                  plain
                  @click="createDemoAgent"
                  :loading="creating"
                >
                  创建演示 Agent
                </el-button>
              </div>
            </el-form-item>

            <el-form-item label="用户输入">
              <el-input
                v-model="userInput"
                type="textarea"
                :rows="5"
                placeholder="例如：分析服务器 CPU 异常，生成报告"
              />
            </el-form-item>

            <el-form-item>
              <el-button
                type="primary"
                size="large"
                style="width: 100%"
                :loading="executing"
                :disabled="!selectedAgentId"
                @click="doExecute"
              >
                <el-icon style="margin-right: 6px"><VideoPlay /></el-icon>
                执行 Agent
              </el-button>
            </el-form-item>
          </el-form>
        </el-card>
      </el-col>

      <!-- 右侧：执行结果 -->
      <el-col :span="14">
        <el-card shadow="never" class="result-card">
          <template #header>
            <span class="card-title">执行结果</span>
            <el-tag
              v-if="result"
              :type="result.success ? 'success' : 'danger'"
              size="small"
              style="margin-left: 12px"
            >
              {{ result.success ? 'SUCCESS' : 'FAILED' }}
            </el-tag>
          </template>

          <el-empty
            v-if="!result && !executing"
            description="尚未执行，请配置 Agent 后点击执行"
          />
          <el-skeleton v-else-if="executing" :rows="6" animated />

          <template v-else>
            <!-- 错误提示 -->
            <el-alert
              v-if="!result.success"
              type="error"
              :title="result.errorMessage || '执行失败'"
              show-icon
              :closable="false"
              class="result-alert"
            />

            <!-- 计划元信息 -->
            <el-descriptions
              v-if="plan"
              :column="3"
              size="small"
              border
              class="plan-meta"
            >
              <el-descriptions-item label="计划名称">{{ plan.name }}</el-descriptions-item>
              <el-descriptions-item label="状态">
                <el-tag size="small" :type="statusType(plan.status)">{{ plan.status }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="耗时">
                {{ result.duration }} ms
              </el-descriptions-item>
              <el-descriptions-item label="TraceId" :span="3">
                <code class="trace-id">{{ result.traceId || '-' }}</code>
              </el-descriptions-item>
            </el-descriptions>

            <div v-if="plan" class="goal-box">
              <span class="goal-label">目标</span>
              <span class="goal-text">{{ plan.goal }}</span>
            </div>

            <!-- 步骤时间线 -->
            <div v-if="plan && plan.steps.length" class="steps-section">
              <h4 class="section-title">执行步骤</h4>
              <el-timeline>
                <el-timeline-item
                  v-for="(step, index) in plan.steps"
                  :key="step.stepId"
                  :type="timelineType(step.status)"
                  :hollow="step.status === 'PENDING'"
                >
                  <div class="step-item">
                    <div class="step-head">
                      <span class="step-index">Step {{ index + 1 }}</span>
                      <span class="step-name">{{ step.name }}</span>
                      <el-tag size="small" :type="statusType(step.status)">
                        {{ step.status }}
                      </el-tag>
                    </div>
                    <div class="step-action">
                      <el-tag size="small" type="warning" effect="plain">{{ step.action }}</el-tag>
                      <span v-if="step.outputKey" class="step-output">→ {{ step.outputKey }}</span>
                    </div>
                    <div v-if="step.description" class="step-desc">{{ step.description }}</div>
                    <div v-if="step.errorMessage" class="step-error">{{ step.errorMessage }}</div>
                    <pre v-if="step.result !== undefined && step.result !== null" class="step-result">{{ formatValue(step.result) }}</pre>
                  </div>
                </el-timeline-item>
              </el-timeline>
            </div>

            <!-- 最终报告 -->
            <div v-if="reportText" class="report-section">
              <h4 class="section-title">最终报告</h4>
              <pre class="report-text">{{ reportText }}</pre>
            </div>

            <!-- 原始响应（可折叠） -->
            <el-collapse class="raw-collapse">
              <el-collapse-item title="原始响应（JSON）">
                <pre class="raw-json">{{ JSON.stringify(result, null, 2) }}</pre>
              </el-collapse-item>
            </el-collapse>
          </template>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { VideoPlay } from '@element-plus/icons-vue'
import { listAgents, createAgent, runtimeExecute } from '@/api'
import type { Agent, ExecutionPlan, RuntimeResult } from '@/types'

const agents = ref<Agent[]>([])
const agentLoading = ref(false)
const creating = ref(false)
const selectedAgentId = ref<number | null>(null)
const userInput = ref('分析服务器 CPU 异常，生成报告')

const executing = ref(false)
const result = ref<RuntimeResult | null>(null)

const plan = computed<ExecutionPlan | undefined>(() => result.value?.plan)
const reportText = computed(() => {
  const data = result.value?.data
  return typeof data === 'string' ? data : ''
})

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

const timelineType = (s?: string) => {
  const t = statusType(s)
  return t === 'danger' ? 'danger' : t === 'success' ? 'success' : t === 'primary' ? 'primary' : 'info'
}

const formatValue = (value: unknown): string => {
  if (typeof value === 'string') return value
  return JSON.stringify(value, null, 2)
}

const loadAgents = async () => {
  agentLoading.value = true
  try {
    const response = await listAgents()
    agents.value = response.data.data || []
    if (agents.value.length > 0 && !selectedAgentId.value) {
      selectedAgentId.value = agents.value[0].id
    }
  } catch {
    ElMessage.error('加载 Agent 列表失败，请确认后端已启动')
  } finally {
    agentLoading.value = false
  }
}

const createDemoAgent = async () => {
  creating.value = true
  try {
    await createAgent({
      name: '服务器监控Agent',
      description: '分析服务器CPU/内存异常并生成报告',
      systemPrompt: '你是一个服务器运维助手，负责分析服务器指标异常'
    })
    ElMessage.success('演示 Agent 创建成功')
    await loadAgents()
  } catch {
    ElMessage.error('创建 Agent 失败')
  } finally {
    creating.value = false
  }
}

const doExecute = async () => {
  if (!selectedAgentId.value) {
    ElMessage.warning('请先选择 Agent')
    return
  }
  executing.value = true
  result.value = null
  try {
    const response = await runtimeExecute({
      agentId: selectedAgentId.value,
      conversationId: 'web-' + Date.now(),
      userInput: userInput.value,
      source: 'WEB',
      userId: 'admin'
    })
    const data = response.data.data
    result.value = data
    if (data.success) {
      ElMessage.success(`执行成功，耗时 ${data.duration} ms`)
    } else {
      ElMessage.error(`执行失败: ${data.errorMessage || '未知错误'}`)
    }
  } catch {
    ElMessage.error('执行请求失败，请确认后端已启动')
  } finally {
    executing.value = false
  }
}

onMounted(loadAgents)
</script>

<style scoped>
.runtime-container {
  max-width: 1400px;
}

.card-title {
  font-weight: 600;
  color: #303133;
}

.agent-select-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

.agent-desc {
  float: right;
  color: #909399;
  font-size: 12px;
  margin-left: 16px;
}

.result-card :deep(.el-card__header) {
  display: flex;
  align-items: center;
}

.result-alert {
  margin-bottom: 16px;
}

.plan-meta {
  margin-bottom: 12px;
}

.trace-id {
  font-size: 12px;
  background: #f5f7fa;
  padding: 2px 6px;
  border-radius: 4px;
}

.goal-box {
  background: #f5f7fa;
  border-radius: 6px;
  padding: 10px 14px;
  margin-bottom: 16px;
}

.goal-label {
  font-size: 13px;
  color: #909399;
  margin-right: 10px;
}

.goal-text {
  font-size: 14px;
  color: #303133;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin: 0 0 12px 0;
}

.steps-section {
  margin-bottom: 20px;
}

.step-item {
  padding: 2px 0;
}

.step-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.step-index {
  font-size: 12px;
  color: #909399;
}

.step-name {
  font-size: 14px;
  font-weight: 500;
  color: #303133;
}

.step-action {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.step-output {
  font-size: 12px;
  color: #909399;
  font-family: monospace;
}

.step-desc {
  margin-top: 6px;
  font-size: 13px;
  color: #606266;
}

.step-error {
  margin-top: 6px;
  font-size: 12px;
  color: #f56c6c;
}

.step-result {
  margin-top: 6px;
  padding: 8px 10px;
  background: #f5f7fa;
  border-radius: 4px;
  font-size: 12px;
  max-height: 120px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}

.report-text {
  background: #1f2937;
  color: #e5e7eb;
  border-radius: 6px;
  padding: 16px;
  font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', Menlo, monospace;
  font-size: 13px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.raw-collapse {
  margin-top: 8px;
}

.raw-json {
  max-height: 320px;
  overflow: auto;
  background: #f5f7fa;
  border-radius: 4px;
  padding: 12px;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
