<script setup lang="ts">
import AppIcon from './AppIcon.vue'
import AppModal from './AppModal.vue'
import { useUiStore } from '@/stores/ui'

/** 全局确认弹层，替代 window.confirm */
const ui = useUiStore()
</script>

<template>
  <AppModal
    :open="ui.confirmState.open"
    :title="ui.confirmState.title"
    width="420px"
    :mask-closable="false"
    @close="ui.resolveConfirm(false)"
  >
    <p v-if="ui.confirmState.message" class="confirm-message">{{ ui.confirmState.message }}</p>

    <template #footer>
      <button class="btn" type="button" @click="ui.resolveConfirm(false)">
        {{ ui.confirmState.cancelText }}
      </button>
      <button
        class="btn"
        :class="ui.confirmState.danger ? 'btn-danger' : 'btn-primary'"
        type="button"
        @click="ui.resolveConfirm(true)"
      >
        <AppIcon v-if="ui.confirmState.danger" name="alert" :size="15" />
        {{ ui.confirmState.confirmText }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.confirm-message {
  font-size: var(--fs-md);
  color: var(--text-secondary);
  line-height: var(--lh-loose);
}
</style>
