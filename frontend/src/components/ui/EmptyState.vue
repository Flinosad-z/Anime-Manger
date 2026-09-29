<script setup lang="ts">
/**
 * 空状态：一句说明 + 一个动作。
 * 插画用线稿「空放映幕」而不是通用图标，保证与放映室主题一致。
 */
withDefaults(
  defineProps<{
    title: string
    description?: string
    /** 紧凑模式：用于列表内部，不占满整屏 */
    compact?: boolean
  }>(),
  { description: '', compact: false },
)
</script>

<template>
  <div class="empty" :class="{ compact }">
    <svg class="empty-art" viewBox="0 0 120 84" fill="none" aria-hidden="true">
      <defs>
        <linearGradient id="empty-beam" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" stop-color="var(--primary)" stop-opacity="0.35" />
          <stop offset="100%" stop-color="var(--primary)" stop-opacity="0" />
        </linearGradient>
      </defs>
      <path d="M14 20 44 30v24L14 64z" fill="url(#empty-beam)" />
      <circle cx="12" cy="42" r="4.5" stroke="var(--border-strong)" stroke-width="1.6" />
      <rect
        x="44"
        y="18"
        width="64"
        height="48"
        rx="5"
        stroke="var(--border-strong)"
        stroke-width="1.6"
        stroke-dasharray="6 5"
      />
      <path d="M66 34.5v15l13-7.5z" stroke="var(--text-muted)" stroke-width="1.5" stroke-linejoin="round" />
    </svg>

    <h3 class="empty-title">{{ title }}</h3>
    <p v-if="description" class="empty-desc">{{ description }}</p>

    <div v-if="$slots.default" class="empty-action">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--sp-3);
  padding: var(--sp-8) var(--sp-5);
  text-align: center;
}

.empty.compact {
  padding: var(--sp-6) var(--sp-4);
}

.empty-art {
  width: 120px;
  height: 84px;
  opacity: 0.9;
}

.empty.compact .empty-art {
  width: 92px;
  height: 64px;
}

.empty-title {
  font-size: var(--fs-lg);
  font-weight: 600;
  color: var(--text-primary);
}

.empty-desc {
  max-width: 44ch;
  font-size: var(--fs-base);
  color: var(--text-secondary);
  line-height: var(--lh-loose);
}

.empty-action {
  margin-top: var(--sp-2);
  display: flex;
  gap: var(--sp-2);
  flex-wrap: wrap;
  justify-content: center;
}
</style>
