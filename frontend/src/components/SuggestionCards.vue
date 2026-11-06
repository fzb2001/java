<template>
  <div class="suggestions">
    <button
      v-for="item in items"
      :key="item.title"
      class="suggestion"
      type="button"
      @click="$emit('pick', item.prompt)"
    >
      <span class="suggestion-text">
        <span class="suggestion-title">{{ item.title }}</span>
        <span class="suggestion-sub">{{ item.sub }}</span>
      </span>
      <el-icon class="suggestion-arrow" :size="15"><ArrowRight /></el-icon>
    </button>
  </div>
</template>

<script setup lang="ts">
import { ArrowRight } from '@element-plus/icons-vue'
import type { SuggestionItem } from '@/types'

defineProps<{ items: SuggestionItem[] }>()
defineEmits<{ (e: 'pick', prompt: string): void }>()
</script>

<style scoped>
.suggestions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  width: 100%;
  max-width: 640px;
  margin-top: 28px;
}

.suggestion {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 16px;
  border: 1px solid var(--app-border);
  border-radius: 14px;
  background: transparent;
  color: var(--app-text);
  text-align: left;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.suggestion:hover {
  background: var(--app-hover);
  border-color: var(--app-border-strong);
}

.suggestion-text {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.suggestion-title {
  font-size: 13px;
  font-weight: 600;
}

.suggestion-sub {
  font-size: 12px;
  color: var(--app-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.suggestion-arrow {
  flex-shrink: 0;
  color: var(--app-text-muted);
}

@media (max-width: 640px) {
  .suggestions {
    grid-template-columns: 1fr;
  }
}
</style>
