<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import AppIcon from './AppIcon.vue'

/** 自绘 Modal（不使用 window.confirm / alert） */
const props = withDefaults(
  defineProps<{
    open: boolean
    title?: string
    subtitle?: string
    width?: string
    /** 点击遮罩是否关闭 */
    maskClosable?: boolean
  }>(),
  { title: '', subtitle: '', width: '480px', maskClosable: true },
)

const emit = defineEmits<{ (e: 'close'): void }>()

const panel = ref<HTMLElement | null>(null)

function close() {
  emit('close')
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') {
    event.stopPropagation()
    close()
    return
  }
  // 简易焦点收束：Tab 在弹层内循环
  if (event.key === 'Tab' && panel.value) {
    const focusables = panel.value.querySelectorAll<HTMLElement>(
      'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])',
    )
    if (!focusables.length) return
    const first = focusables[0]
    const last = focusables[focusables.length - 1]
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault()
      last.focus()
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault()
      first.focus()
    }
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      window.addEventListener('keydown', onKeydown)
      requestAnimationFrame(() => {
        const target = panel.value?.querySelector<HTMLElement>(
          'input, textarea, select, button:not(.modal-close)',
        )
        target?.focus()
      })
    } else {
      window.removeEventListener('keydown', onKeydown)
    }
  },
)

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="props.open" class="modal-mask" @click.self="props.maskClosable && close()">
        <div
          ref="panel"
          class="modal-panel"
          :style="{ width: props.width }"
          role="dialog"
          aria-modal="true"
          :aria-label="props.title || undefined"
        >
          <header v-if="props.title" class="modal-head">
            <div class="modal-head-text">
              <h3 class="modal-title">{{ props.title }}</h3>
              <p v-if="props.subtitle" class="modal-subtitle">{{ props.subtitle }}</p>
            </div>
            <button class="btn btn-ghost btn-icon modal-close" type="button" title="关闭" @click="close">
              <AppIcon name="close" :size="16" />
            </button>
          </header>

          <div class="modal-body">
            <slot />
          </div>

          <footer v-if="$slots.footer" class="modal-foot">
            <slot name="footer" />
          </footer>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-mask {
  position: fixed;
  inset: 0;
  z-index: var(--z-modal);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--sp-5);
  background: rgba(5, 6, 9, 0.72);
  backdrop-filter: blur(6px);
}

.modal-panel {
  max-width: 100%;
  max-height: calc(100vh - 96px);
  display: flex;
  flex-direction: column;
  background: var(--bg-elevated);
  border: 1px solid var(--border-hover);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-lg);
  overflow: hidden;
}

.modal-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--sp-4);
  padding: var(--sp-5) var(--sp-5) var(--sp-4);
  border-bottom: 1px solid var(--border);
}

.modal-title {
  font-family: var(--font-display);
  font-size: var(--fs-lg);
  font-weight: 600;
}

.modal-subtitle {
  margin-top: var(--sp-1);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.modal-body {
  padding: var(--sp-5);
  overflow-y: auto;
}

.modal-foot {
  display: flex;
  justify-content: flex-end;
  gap: var(--sp-2);
  padding: var(--sp-4) var(--sp-5);
  border-top: 1px solid var(--border);
  background: rgba(0, 0, 0, 0.16);
}

.modal-enter-active,
.modal-leave-active {
  transition: opacity var(--dur) var(--ease-out);
}

.modal-enter-active .modal-panel,
.modal-leave-active .modal-panel {
  transition: transform var(--dur) var(--ease-out), opacity var(--dur) var(--ease-out);
}

.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}

.modal-enter-from .modal-panel,
.modal-leave-to .modal-panel {
  transform: translateY(10px) scale(0.985);
  opacity: 0;
}
</style>
