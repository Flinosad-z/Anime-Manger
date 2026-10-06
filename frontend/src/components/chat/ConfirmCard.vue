<script setup lang="ts">
import { computed } from 'vue'
import type { PendingConfirm } from '@/api/types'

/**
 * 一张待确认卡片。
 *
 * 为什么要它：删除是**不可逆**的，而这次是模型在发起 —— 模型看错一个 hash，
 * 用户几十 GB 的合集连着磁盘文件就没了，全程没有第二次机会。
 * 所以删除这个动作必须由人在界面上点一下，模型只能登记、不能执行（规格 4.7）。
 */
const props = defineProps<{
  confirm: PendingConfirm
  /** 点按钮时由父组件落到 store */
  onDecide: (id: string, approve: boolean) => void
}>()

const STATUS_TEXT: Record<PendingConfirm['status'], string> = {
  pending: '等待你确认',
  running: '正在执行…',
  done: '已执行',
  cancelled: '已取消',
  failed: '执行失败',
}

const statusText = computed(() => STATUS_TEXT[props.confirm.status])
const busy = computed(() => props.confirm.status === 'running')
const decided = computed(() => props.confirm.status !== 'pending')
</script>

<template>
  <div class="confirm-card" :class="confirm.status">
    <div class="confirm-head">
      <span class="confirm-badge">{{ statusText }}</span>
      <span class="confirm-action">{{ confirm.action === 'deleteDownload' ? '删除下载任务' : confirm.action }}</span>
    </div>

    <p class="confirm-summary">{{ confirm.summary }}</p>

    <p v-if="confirm.message" class="confirm-result">{{ confirm.message }}</p>

    <!-- 只在还没决定时给按钮。点过一次就收起来，避免重复点击 ——
         后端那边同一条动作取过即失效，第二次点只会得到「已失效」。 -->
    <div v-if="!decided" class="confirm-actions">
      <button class="btn btn-sm btn-danger" :disabled="busy" @click="onDecide(confirm.id, true)">
        确认删除
      </button>
      <button class="btn btn-sm btn-ghost" :disabled="busy" @click="onDecide(confirm.id, false)">
        取消
      </button>
    </div>
  </div>
</template>

<style scoped>
.confirm-card {
  margin-top: var(--sp-3);
  padding: var(--sp-3) var(--sp-4);
  border: 1px solid rgba(239, 68, 68, 0.35);
  border-radius: var(--radius);
  background: var(--danger-soft);
}

.confirm-card.done {
  border-color: var(--border);
  background: var(--bg-elevated);
}

.confirm-card.cancelled {
  border-color: var(--border);
  background: var(--bg-elevated);
  opacity: 0.75;
}

.confirm-card.failed {
  border-color: var(--danger);
}

.confirm-head {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  margin-bottom: var(--sp-2);
}

.confirm-badge {
  font-size: var(--fs-xs);
  font-weight: 600;
  color: var(--danger);
}

.confirm-card.done .confirm-badge,
.confirm-card.cancelled .confirm-badge {
  color: var(--text-secondary);
}

.confirm-action {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.confirm-summary {
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  color: var(--text-primary);
  word-break: break-word;
}

.confirm-result {
  margin-top: var(--sp-2);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.confirm-card.failed .confirm-result {
  color: var(--danger);
}

.confirm-actions {
  display: flex;
  gap: var(--sp-2);
  margin-top: var(--sp-3);
}
</style>
