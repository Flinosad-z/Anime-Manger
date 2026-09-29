<script setup lang="ts">
import { computed } from 'vue'

/** 细进度条。0~1。用于下载进度、观看进度、集数完成度。 */
const props = withDefaults(
  defineProps<{
    value: number
    tone?: 'primary' | 'accent' | 'gold' | 'muted'
    height?: number
    /** 显示 indeterminate 态的滑块动画 */
    animated?: boolean
    label?: string
  }>(),
  { tone: 'primary', height: 4, animated: false, label: '' },
)

const percent = computed(() => Math.max(0, Math.min(1, props.value || 0)) * 100)
</script>

<template>
  <div
    class="progress"
    :class="[`tone-${props.tone}`, { animated: props.animated }]"
    :style="{ '--track-h': `${props.height}px` }"
    role="progressbar"
    :aria-valuenow="Math.round(percent)"
    aria-valuemin="0"
    aria-valuemax="100"
    :aria-label="props.label || undefined"
  >
    <div class="progress-fill" :style="{ width: `${percent}%` }">
      <span class="progress-head" />
    </div>
  </div>
</template>

<style scoped>
.progress {
  position: relative;
  width: 100%;
  height: var(--track-h);
  background: rgba(255, 255, 255, 0.08);
  border-radius: var(--radius-pill);
  overflow: hidden;
}

.progress-fill {
  position: relative;
  height: 100%;
  border-radius: inherit;
  background: var(--bar-color);
  transition: width var(--dur-slow) var(--ease-out);
}

/* 进度头部的微光：进度在动时才出现，是「正在发生」的信号 */
.progress-head {
  position: absolute;
  right: 0;
  top: 50%;
  width: 22px;
  height: 100%;
  transform: translateY(-50%);
  background: linear-gradient(90deg, transparent, var(--bar-glow));
  opacity: 0.9;
}

.tone-primary {
  --bar-color: linear-gradient(90deg, var(--primary-dim), var(--primary));
  --bar-glow: rgba(244, 63, 110, 0.55);
}

.tone-accent {
  --bar-color: linear-gradient(90deg, var(--accent-dim), var(--accent));
  --bar-glow: rgba(45, 212, 191, 0.5);
}

.tone-gold {
  --bar-color: linear-gradient(90deg, #c9902b, var(--gold));
  --bar-glow: rgba(245, 184, 65, 0.5);
}

.tone-muted {
  --bar-color: #4a5262;
  --bar-glow: rgba(255, 255, 255, 0.15);
}

.animated .progress-fill {
  background-size: 200% 100%;
  animation: bar-flow 1.8s linear infinite;
}

@keyframes bar-flow {
  from {
    background-position: 0 0;
  }
  to {
    background-position: 200% 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .animated .progress-fill {
    animation: none;
  }
}
</style>
