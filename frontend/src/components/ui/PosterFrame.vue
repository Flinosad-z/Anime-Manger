<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { posterInitial, posterStyle } from '@/utils/poster'

/**
 * 封面框：固定 2:3，懒加载，加载前显示占位色块。
 * 无封面或加载失败时，退化为「排版式封面」（同主题配色的渐变 + 大字号首字）。
 */
const props = withDefaults(
  defineProps<{
    src?: string | null
    title: string
    /** 兜底配色的稳定种子，默认取标题 */
    seed?: string
    ratio?: string
    eager?: boolean
  }>(),
  { src: null, seed: undefined, ratio: '2 / 3', eager: false },
)

const loaded = ref(false)
const failed = ref(false)

const useFallback = computed(() => !props.src || failed.value)
const style = computed(() => posterStyle(props.seed ?? props.title))
const initial = computed(() => posterInitial(props.title))

watch(
  () => props.src,
  () => {
    loaded.value = false
    failed.value = false
  },
)
</script>

<template>
  <div class="poster-frame" :style="{ aspectRatio: props.ratio }">
    <!-- 兜底层：始终存在，图片盖在上面，避免闪白 -->
    <div class="poster-fallback" :class="{ 'is-visible': useFallback }" :style="style">
      <span class="poster-initial">{{ initial }}</span>
      <span class="poster-caption">{{ props.title }}</span>
    </div>

    <img
      v-if="props.src && !failed"
      class="poster-img"
      :class="{ 'is-loaded': loaded }"
      :src="props.src"
      :alt="props.title"
      :loading="props.eager ? 'eager' : 'lazy'"
      decoding="async"
      @load="loaded = true"
      @error="failed = true"
    />

    <div v-if="!useFallback && !loaded" class="poster-shimmer" />
  </div>
</template>

<style scoped>
.poster-frame {
  position: relative;
  width: 100%;
  overflow: hidden;
  background: var(--bg-sunken);
  border-radius: inherit;
  isolation: isolate;
}

.poster-fallback {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  gap: var(--sp-1);
  padding: var(--sp-3);
  opacity: 0;
  transition: opacity var(--dur) var(--ease-out);
}

.poster-fallback.is-visible {
  opacity: 1;
}

/* 大字号首字：作为封面主视觉，不是装饰 */
.poster-initial {
  position: absolute;
  top: -6%;
  right: -2%;
  font-family: var(--font-display);
  font-size: 7.5rem;
  font-weight: 700;
  line-height: 0.86;
  color: var(--poster-ink, var(--primary));
  opacity: 0.16;
  letter-spacing: -0.04em;
  user-select: none;
}

.poster-caption {
  position: relative;
  font-size: var(--fs-sm);
  font-weight: 500;
  line-height: var(--lh-tight);
  color: var(--text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.poster-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0;
  transition: opacity var(--dur-slow) var(--ease-out);
}

.poster-img.is-loaded {
  opacity: 1;
}

.poster-shimmer {
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.05), transparent);
  animation: poster-sweep 1.6s var(--ease-out) infinite;
}

@keyframes poster-sweep {
  from {
    transform: translateX(-100%);
  }
  to {
    transform: translateX(100%);
  }
}

@media (prefers-reduced-motion: reduce) {
  .poster-shimmer {
    animation: none;
  }
}
</style>
