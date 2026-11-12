<template>
  <router-view />
</template>

<script setup lang="ts"></script>

<style>
/* ================= 设计令牌 ================= */
:root {
  --brand-1: #6366f1;
  --brand-2: #8b5cf6;
  --brand-soft: #eef2ff;

  --bg: #f6f7fb;
  --surface: #ffffff;
  --border: #e6e9f2;

  --text: #0f172a;
  --text-2: #475569;
  --text-3: #94a3b8;

  --ok: #10b981;
  --warn: #f59e0b;
  --danger: #ef4444;

  --shadow-sm: 0 1px 2px rgba(15, 23, 42, 0.06);
  --shadow-md: 0 10px 28px -18px rgba(15, 23, 42, 0.4);
  --shadow-lg: 0 24px 60px -30px rgba(15, 23, 42, 0.45);

  /* Element Plus 主题对齐品牌色 */
  --el-color-primary: #6366f1;
  --el-color-primary-light-3: #818cf8;
  --el-color-primary-light-5: #a5b4fc;
  --el-color-primary-light-7: #c7d2fe;
  --el-color-primary-light-8: #ddd6fe;
  --el-color-primary-light-9: #eef2ff;
  --el-color-primary-dark-2: #4f46e5;
  --el-border-radius-base: 10px;
}

* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

html,
body {
  height: 100%;
}

body {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB',
    'Microsoft YaHei', Roboto, Helvetica, Arial, sans-serif;
  font-size: 14px;
  color: var(--text);
  background: var(--bg);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

#app {
  height: 100%;
}

button {
  font-family: inherit;
}

/* ================= 滚动条 ================= */
::-webkit-scrollbar {
  width: 10px;
  height: 10px;
}

::-webkit-scrollbar-track {
  background: transparent;
}

::-webkit-scrollbar-thumb {
  background: rgba(148, 163, 184, 0.35);
  border-radius: 999px;
  border: 3px solid transparent;
  background-clip: content-box;
}

::-webkit-scrollbar-thumb:hover {
  background: rgba(148, 163, 184, 0.6);
  background-clip: content-box;
}

/* 深色侧栏内的滚动条更低调 */
.sidebar ::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.12);
  background-clip: content-box;
}
</style>
