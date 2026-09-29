<script setup lang="ts">
import AppIcon from './AppIcon.vue'
import { useUiStore } from '@/stores/ui'

const ui = useUiStore()

const ICON: Record<string, string> = {
  info: 'info',
  success: 'check-circle',
  error: 'alert-circle',
  warn: 'alert',
}
</script>

<template>
  <Teleport to="body">
    <div class="toast-host" role="status" aria-live="polite">
      <TransitionGroup name="toast">
        <div v-for="item in ui.toasts" :key="item.id" class="toast" :class="`tone-${item.tone}`">
          <span class="toast-icon">
            <AppIcon :name="ICON[item.tone]" :size="16" />
          </span>
          <div class="toast-text">
            <p class="toast-title">{{ item.title }}</p>
            <p v-if="item.detail" class="toast-detail">{{ item.detail }}</p>
          </div>
          <button class="toast-close" type="button" title="关闭提示" @click="ui.dismissToast(item.id)">
            <AppIcon name="close" :size="13" />
          </button>
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>

<style scoped>
.toast-host {
  position: fixed;
  right: var(--sp-5);
  bottom: var(--sp-5);
  z-index: var(--z-toast);
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  pointer-events: none;
}

.toast {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-3);
  width: 340px;
  max-width: calc(100vw - 48px);
  padding: var(--sp-3) var(--sp-3) var(--sp-3) var(--sp-4);
  background: var(--bg-elevated);
  border: 1px solid var(--border-hover);
  border-left: 2px solid var(--tone);
  border-radius: var(--radius);
  box-shadow: var(--shadow-lg);
  pointer-events: auto;
}

.tone-info {
  --tone: var(--info);
}

.tone-success {
  --tone: var(--accent);
}

.tone-error {
  --tone: var(--danger);
}

.tone-warn {
  --tone: var(--gold);
}

.toast-icon {
  margin-top: 1px;
  color: var(--tone);
}

.toast-text {
  flex: 1;
  min-width: 0;
}

.toast-title {
  font-size: var(--fs-base);
  font-weight: 500;
  color: var(--text-primary);
}

.toast-detail {
  margin-top: 2px;
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  line-height: var(--lh-normal);
}

.toast-close {
  color: var(--text-muted);
  padding: 2px;
  border-radius: var(--radius-sm);
  transition: color var(--dur-fast) var(--ease-out);
}

.toast-close:hover {
  color: var(--text-primary);
}

.toast-enter-active,
.toast-leave-active {
  transition: opacity var(--dur) var(--ease-out), transform var(--dur) var(--ease-out);
}

.toast-enter-from {
  opacity: 0;
  transform: translateX(16px);
}

.toast-leave-to {
  opacity: 0;
  transform: translateX(16px) scale(0.98);
}
</style>
