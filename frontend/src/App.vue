<template>
  <router-view />
</template>

<script setup lang="ts">
</script>

<style>
/* ---------- Design tokens ---------- */
:root {
  --el-color-primary: #10a37f;
  --el-color-primary-light-3: #4fbca1;
  --el-color-primary-light-5: #8ed6c3;
  --el-color-primary-light-7: #c6ebe2;
  --el-color-primary-light-8: #ddf4ee;
  --el-color-primary-light-9: #edf9f6;
  --el-color-primary-dark-2: #0d8b6c;

  --el-border-radius-base: 8px;
  --el-border-radius-small: 6px;
  --el-card-border-radius: 10px;
  --el-font-size-base: 14px;

  --app-bg: #f9f9f9;
  --app-surface: #ffffff;
  --app-border: #e5e5e5;
  --app-border-strong: #d4d4d4;
  --app-text: #0d0d0d;
  --app-text-secondary: #4d4d4d;
  --app-text-muted: #8f8f8f;
  --app-sidebar-bg: #f9f9f9;
  --app-hover: rgba(0, 0, 0, 0.05);
  --app-accent: #10a37f;
  --app-accent-dark: #0d8b6c;
  --app-accent-soft: rgba(16, 163, 127, 0.12);
  --app-danger: #dc2626;
  --app-danger-soft: #fef2f2;
  --app-warning: #b45309;
  --app-warning-soft: #fffbeb;
  --app-warning-border: #fde68a;
  --app-success: #059669;
  --app-radius: 10px;
  --app-shadow-sm: 0 1px 2px rgba(16, 24, 40, 0.06);
  --app-shadow-md: 0 4px 14px rgba(16, 24, 40, 0.1);
  --app-font-mono: 'SFMono-Regular', 'JetBrains Mono', Consolas, 'Liberation Mono', Menlo, monospace;
}

/* 深色主题 */
:root[data-theme='dark'] {
  --el-color-primary: #10a37f;
  --el-color-primary-light-3: #4fbca1;
  --el-color-primary-light-5: #8ed6c3;
  --el-color-primary-light-7: #c6ebe2;
  --el-color-primary-light-8: #ddf4ee;
  --el-color-primary-light-9: #edf9f6;
  --el-color-primary-dark-2: #0d8b6c;

  --app-bg: #212121;
  --app-surface: #2f2f2f;
  --app-border: #3d3d3d;
  --app-border-strong: #4d4d4d;
  --app-text: #ececec;
  --app-text-secondary: #b5b5b5;
  --app-text-muted: #8f8f8f;
  --app-sidebar-bg: #171717;
  --app-hover: rgba(255, 255, 255, 0.07);
  --app-accent: #10a37f;
  --app-accent-dark: #12c091;
  --app-accent-soft: rgba(16, 163, 127, 0.22);
  --app-danger: #f87171;
  --app-danger-soft: rgba(248, 113, 113, 0.16);
  --app-warning: #fbbf24;
  --app-warning-soft: rgba(251, 191, 36, 0.14);
  --app-warning-border: rgba(251, 191, 36, 0.4);
  --app-success: #34d399;
  --app-shadow-sm: 0 1px 2px rgba(0, 0, 0, 0.3);
  --app-shadow-md: 0 4px 14px rgba(0, 0, 0, 0.4);
}

* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

html,
body,
#app {
  height: 100%;
}

body {
  font-family:
    -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB',
    'Microsoft YaHei', Roboto, Oxygen, Ubuntu, Cantarell, 'Helvetica Neue', sans-serif;
  font-size: 14px;
  color: var(--app-text);
  background-color: var(--app-bg);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

::selection {
  background: var(--app-accent-soft);
}

/* Visible, consistent keyboard focus */
:focus-visible {
  outline: 2px solid var(--app-accent);
  outline-offset: 2px;
  border-radius: 4px;
}

/* Slim, quiet scrollbars */
::-webkit-scrollbar {
  width: 10px;
  height: 10px;
}

::-webkit-scrollbar-thumb {
  background: var(--app-border-strong);
  border-radius: 8px;
  border: 2px solid transparent;
  background-clip: content-box;
}

::-webkit-scrollbar-thumb:hover {
  background: var(--app-text-muted);
  background-clip: content-box;
}

::-webkit-scrollbar-track {
  background: transparent;
}

/* Shared surface styles used across views */
.app-panel {
  background: var(--app-surface);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius);
  box-shadow: var(--app-shadow-sm);
}

.mono {
  font-family: var(--app-font-mono);
}

/* Respect users who prefer reduced motion */
@media (prefers-reduced-motion: reduce) {
  *,
  *::before,
  *::after {
    animation-duration: 0.01ms !important;
    animation-iteration-count: 1 !important;
    transition-duration: 0.01ms !important;
    scroll-behavior: auto !important;
  }
}
</style>
