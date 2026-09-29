<script setup lang="ts">
import SkeletonBlock from './SkeletonBlock.vue'

/** 统计块：数字是主角（tabular-nums 对齐），标签退到次要位置 */
withDefaults(
  defineProps<{
    label: string
    value: number | string
    unit?: string
    hint?: string
    loading?: boolean
    tone?: 'default' | 'primary' | 'accent' | 'gold'
  }>(),
  { unit: '', hint: '', loading: false, tone: 'default' },
)
</script>

<template>
  <div class="stat" :class="`tone-${tone}`">
    <span class="stat-label">{{ label }}</span>
    <SkeletonBlock v-if="loading" width="64px" height="26px" />
    <p v-else class="stat-value num">
      {{ value }}<span v-if="unit" class="stat-unit">{{ unit }}</span>
    </p>
    <span v-if="hint" class="stat-hint">{{ hint }}</span>
  </div>
</template>

<style scoped>
.stat {
  display: flex;
  flex-direction: column;
  gap: var(--sp-1);
  padding: var(--sp-4) var(--sp-5);
  min-width: 0;
}

.stat-label {
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.stat-value {
  font-family: var(--font-display);
  font-size: var(--fs-3xl);
  font-weight: 500;
  line-height: 1.1;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.stat-unit {
  margin-left: 3px;
  font-size: var(--fs-md);
  font-weight: 400;
  color: var(--text-muted);
}

.stat-hint {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.tone-primary .stat-value {
  color: #ff7d9e;
}

.tone-accent .stat-value {
  color: var(--accent);
}

.tone-gold .stat-value {
  color: var(--gold);
}
</style>
