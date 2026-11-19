import type { PlanStatus, PlanStepStatus } from '@/types'

/**
 * 枚举 → 中文
 * <p>
 * 后端在 SSE done 里发的是枚举名（FINISHED / STEP_EXECUTING），
 * 直接渲染会把内部状态名暴露给用户，这里统一转成人话。
 */

const PLAN_LABELS: Record<PlanStatus, string> = {
  CREATED: '已创建',
  RUNNING: '执行中',
  STEP_EXECUTING: '步骤执行中',
  REFLECTION: '反思中',
  FINISHED: '已完成',
  FAILED: '执行失败'
}

const STEP_LABELS: Record<PlanStepStatus, string> = {
  PENDING: '待执行',
  RUNNING: '执行中',
  SUCCESS: '成功',
  FAILED: '失败',
  SKIPPED: '已跳过'
}

/** 未知值原样返回，避免后端新增枚举时前端显示空白 */
export function planStatusLabel(status?: string | null): string {
  if (!status) return ''
  return PLAN_LABELS[status as PlanStatus] ?? status
}

export function stepStatusLabel(status?: string | null): string {
  if (!status) return ''
  return STEP_LABELS[status as PlanStepStatus] ?? status
}
