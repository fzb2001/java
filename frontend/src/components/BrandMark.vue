<template>
  <svg
    class="brand-mark"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden="true"
  >
    <path
      d="M12 1.6c.35 0 .66.23.77.57l1.77 5.13a4.2 4.2 0 0 0 2.16 2.16l5.13 1.77a.8.8 0 0 1 0 1.54l-5.13 1.77a4.2 4.2 0 0 0-2.16 2.16l-1.77 5.13a.8.8 0 0 1-1.54 0l-1.77-5.13a4.2 4.2 0 0 0-2.16-2.16L2.17 12.6a.8.8 0 0 1 0-1.54l5.13-1.77A4.2 4.2 0 0 0 9.46 7.3l1.77-5.13A.8.8 0 0 1 12 1.6Z"
      fill="currentColor"
    />
  </svg>
</template>

<script setup lang="ts">
withDefaults(defineProps<{ size?: number }>(), { size: 20 })
</script>

<style scoped>
.brand-mark {
  display: block;
  flex-shrink: 0;
}
</style>
