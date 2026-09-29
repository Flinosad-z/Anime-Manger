<script setup lang="ts">
import SkeletonBlock from './SkeletonBlock.vue'

/** 海报卡骨架：与真实卡片同尺寸，避免加载完成时布局跳动 */
withDefaults(defineProps<{ count?: number }>(), { count: 12 })
</script>

<template>
  <div class="poster-skeletons">
    <div v-for="i in count" :key="i" class="poster-skeleton">
      <div class="skeleton poster-skeleton-art" />
      <SkeletonBlock height="13px" width="82%" />
      <SkeletonBlock height="11px" width="48%" />
    </div>
  </div>
</template>

<style scoped>
.poster-skeletons {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(168px, 1fr));
  gap: var(--sp-5) var(--sp-4);
}

.poster-skeleton {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.poster-skeleton-art {
  aspect-ratio: 2 / 3;
  border-radius: var(--radius);
}
</style>
