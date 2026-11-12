<template>
  <div class="report">
    <div class="report-head">
      <span class="report-mark"></span>
      <span class="report-title">{{ title }}</span>
      <button class="copy-btn" type="button" @click="copy">复制</button>
    </div>

    <div class="report-body">
      <template v-for="(row, i) in rows" :key="i">
        <div v-if="row.type === 'divider'" class="divider"></div>

        <div v-else-if="row.type === 'list'" class="list-item">
          <span class="list-index">{{ row.index }}</span>
          <span class="list-text">{{ row.value }}</span>
        </div>

        <div v-else-if="row.type === 'field'" class="field">
          <span class="field-label">{{ row.label }}</span>
          <span class="field-value" :class="valueClass(row.value)">{{ row.value }}</span>
        </div>

        <p v-else class="text">{{ row.value }}</p>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps<{ content: string }>()

type Row =
  | { type: 'divider' }
  | { type: 'list'; index: string; value: string }
  | { type: 'field'; label: string; value: string }
  | { type: 'text'; value: string }

/**
 * 解析报告文本
 * <p>
 * 后端 GenerateReportTool 的输出是固定格式：
 * `========== 标题 ==========` / `----` 分隔 / `键: 值` / `  1. 明细`
 * 这里只做展示层解析，不改动原始文本（复制仍是原文）。
 */
const parsed = computed(() => {
  const lines = (props.content || '').split(/\r?\n/)
  const rows: Row[] = []
  let title = '执行结果'
  let titleTaken = false

  for (const raw of lines) {
    const line = raw.replace(/\s+$/, '')
    if (!line.trim()) continue

    // 首尾都是分隔线：只有第一处带文字的算标题，结尾那行纯等号要跳过
    const titleMatch = line.match(/^={5,}\s*(.+?)\s*={5,}$/)
    if (titleMatch) {
      const candidate = titleMatch[1].trim()
      if (!titleTaken && !/^=+$/.test(candidate)) {
        title = candidate
        titleTaken = true
      }
      continue
    }
    if (/^=+$/.test(line.trim())) continue

    if (/^-{3,}$/.test(line.trim())) {
      rows.push({ type: 'divider' })
      continue
    }

    const listMatch = line.match(/^\s*(\d+)\.\s*(.+)$/)
    if (listMatch) {
      rows.push({ type: 'list', index: listMatch[1], value: listMatch[2] })
      continue
    }

    // 标签最多 24 字（允许空格，如「CPU 使用率」），冒号后必须有值
    const fieldMatch = line.match(/^([^:：]{1,24})[:：]\s*(.+)$/)
    if (fieldMatch) {
      rows.push({ type: 'field', label: fieldMatch[1].trim(), value: fieldMatch[2].trim() })
      continue
    }

    rows.push({ type: 'text', value: line.trim() })
  }

  return { title, rows }
})

const title = computed(() => parsed.value.title)
const rows = computed(() => parsed.value.rows)

/** 状态类取值着色：涨=红不适用，这里按健康状态语义着色 */
function valueClass(value: string): string {
  if (/CRITICAL|异常|失败|ERROR/i.test(value)) return 'is-danger'
  if (/WARNING|告警|警告/i.test(value)) return 'is-warn'
  if (/NORMAL|正常|HEALTHY/i.test(value)) return 'is-ok'
  return ''
}

async function copy() {
  try {
    await navigator.clipboard.writeText(props.content)
    ElMessage.success('报告已复制')
  } catch {
    ElMessage.warning('浏览器不允许访问剪贴板')
  }
}
</script>

<style scoped>
.report {
  border: 1px solid var(--border, #e6e9f2);
  border-radius: 14px;
  background: #fff;
  overflow: hidden;
  box-shadow: var(--shadow-sm, 0 1px 2px rgba(15, 23, 42, 0.06));
}

.report-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  background: linear-gradient(180deg, #fafbff 0%, #f4f6fd 100%);
  border-bottom: 1px solid var(--border, #e6e9f2);
}

.report-mark {
  width: 8px;
  height: 8px;
  border-radius: 3px;
  background: linear-gradient(135deg, var(--brand-1, #6366f1), var(--brand-2, #8b5cf6));
  flex-shrink: 0;
}

.report-title {
  flex: 1;
  font-size: 13px;
  font-weight: 600;
  color: var(--text, #0f172a);
  letter-spacing: 0.2px;
}

.copy-btn {
  border: 1px solid var(--border, #e6e9f2);
  background: #fff;
  color: var(--text-3, #94a3b8);
  font-size: 12px;
  padding: 3px 10px;
  border-radius: 999px;
  cursor: pointer;
  transition: all 0.18s ease;
}

.copy-btn:hover {
  color: var(--brand-1, #6366f1);
  border-color: #c7d2fe;
  background: #f5f3ff;
}

.report-body {
  padding: 6px 4px 10px;
}

.divider {
  height: 1px;
  margin: 8px 12px;
  background: repeating-linear-gradient(
    90deg,
    var(--border, #e6e9f2) 0 6px,
    transparent 6px 10px
  );
}

.field {
  display: grid;
  grid-template-columns: 104px 1fr;
  align-items: baseline;
  gap: 12px;
  padding: 7px 18px;
  font-size: 14px;
}

.field-label {
  color: var(--text-3, #94a3b8);
  white-space: nowrap;
}

.field-value {
  color: var(--text, #0f172a);
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  word-break: break-word;
}

.field-value.is-ok {
  color: var(--ok, #10b981);
}
.field-value.is-warn {
  color: var(--warn, #f59e0b);
}
.field-value.is-danger {
  color: var(--danger, #ef4444);
}

.list-item {
  display: flex;
  gap: 10px;
  padding: 6px 16px;
  font-size: 14px;
  line-height: 1.65;
  color: var(--text-2, #475569);
}

.list-index {
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  margin-top: 2px;
  border-radius: 6px;
  background: var(--brand-soft, #eef2ff);
  color: var(--brand-1, #6366f1);
  font-size: 11px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.list-text {
  flex: 1;
  word-break: break-word;
}

.text {
  margin: 0;
  padding: 6px 16px;
  font-size: 14px;
  line-height: 1.7;
  color: var(--text-2, #475569);
  word-break: break-word;
}
</style>
