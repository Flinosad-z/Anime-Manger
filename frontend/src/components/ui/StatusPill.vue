<script setup lang="ts">
import type { Tone } from '@/utils/status'

/** 状态胶囊：颜色只表达状态，不做装饰 */
withDefaults(
  defineProps<{
    label: string
    tone?: Tone
    /** 状态点：有「实时性」含义的状态才显示呼吸效果 */
    dot?: boolean
    pulse?: boolean
  }>(),
  { tone: 'muted', dot: false, pulse: false },
)
</script>

<template>
  <span class="status-pill" :class="`tone-${tone}`">
    <span v-if="dot" class="dot" :class="{ pulse }" />
    <slot>{{ label }}</slot>
  </span>
</template>

<style scoped>
.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 22px;
  padding: 0 var(--sp-2);
  border-radius: var(--radius-sm);
  border: 1px solid var(--tone-border);
  background: var(--tone-bg);
  color: var(--tone-fg);
  font-size: var(--fs-xs);
  font-weight: 500;
  white-space: nowrap;
}

.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
  flex: none;
}

.dot.pulse {
  animation: pill-pulse 1.6s var(--ease-out) infinite;
}

@keyframes pill-pulse {
  0%,
  100% {
    opacity: 1;
    box-shadow: 0 0 0 0 currentColor;
  }
  50% {
    opacity: 0.6;
    box-shadow: 0 0 0 3px transparent;
  }
}

@media (prefers-reduced-motion: reduce) {
  .dot.pulse {
    animation: none;
  }
}

.tone-primary {
  --tone-fg: #ff7d9e;
  --tone-bg: var(--primary-soft);
  --tone-border: var(--primary-line);
}

.tone-accent {
  --tone-fg: var(--accent);
  --tone-bg: var(--accent-soft);
  --tone-border: rgba(45, 212, 191, 0.35);
}

.tone-gold {
  --tone-fg: var(--gold);
  --tone-bg: var(--gold-soft);
  --tone-border: rgba(245, 184, 65, 0.35);
}

.tone-danger {
  --tone-fg: var(--danger);
  --tone-bg: var(--danger-soft);
  --tone-border: rgba(239, 68, 68, 0.35);
}

.tone-info {
  --tone-fg: var(--info);
  --tone-bg: var(--info-soft);
  --tone-border: rgba(110, 168, 254, 0.35);
}

.tone-muted {
  --tone-fg: var(--text-secondary);
  --tone-bg: var(--bg-sunken);
  --tone-border: var(--border);
}
</style>
