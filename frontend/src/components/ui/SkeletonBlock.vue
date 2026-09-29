<script setup lang="ts">
/** 骨架块：所有 loading 态的最小单元，避免出现转圈图标 */
withDefaults(
  defineProps<{
    width?: string
    height?: string
    radius?: string
    /** 多行文本骨架的行数 */
    lines?: number
  }>(),
  { width: '100%', height: '14px', radius: 'var(--radius-sm)', lines: 0 },
)
</script>

<template>
  <div v-if="lines > 0" class="skeleton-lines">
    <div
      v-for="i in lines"
      :key="i"
      class="skeleton"
      :style="{
        height,
        width: i === lines && lines > 1 ? '62%' : width,
        borderRadius: radius,
      }"
    />
  </div>
  <div
    v-else
    class="skeleton"
    :style="{ width, height, borderRadius: radius }"
  />
</template>

<style scoped>
.skeleton-lines {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  width: 100%;
}
</style>
