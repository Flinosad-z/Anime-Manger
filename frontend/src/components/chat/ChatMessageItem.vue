<script setup lang="ts">
import ToolStepList from './ToolStepList.vue'
import ConfirmCard from './ConfirmCard.vue'
import type { ChatMessage } from '@/api/types'

/**
 * 一条消息。
 * 用户侧是紧凑气泡，助手侧是整栏正文——因为回答里常常带工具步骤和长文，
 * 套气泡反而把内容挤成一条窄柱。
 */
defineProps<{ message: ChatMessage }>()

/** 卡片自己不碰 store，保持可单独渲染；点按钮时往上抛，由页面落到 store */
const emit = defineEmits<{ decide: [id: string, approve: boolean] }>()
</script>

<template>
  <div class="msg" :class="message.role">
    <div v-if="message.role === 'assistant'" class="msg-mark">
      <svg viewBox="0 0 28 28" fill="none" aria-hidden="true">
        <circle cx="14" cy="14" r="6.4" fill="var(--primary)" />
        <circle cx="14" cy="14" r="2.5" fill="#0B0D12" />
      </svg>
    </div>

    <div class="msg-content">
      <ToolStepList v-if="message.steps?.length" :steps="message.steps" :streaming="message.streaming" />

      <p v-if="message.content" class="msg-text" :class="{ error: message.error }">
        {{ message.content }}<span v-if="message.streaming" class="caret" />
      </p>

      <!-- 流式刚打开、还没有任何内容时，先给一个占位而不是空白 -->
      <p v-else-if="message.streaming && !message.steps?.length" class="msg-text pending">
        <span class="caret" />
      </p>

      <ConfirmCard
        v-for="item in message.confirms ?? []"
        :key="item.id"
        :confirm="item"
        :on-decide="(id, approve) => emit('decide', id, approve)"
      />
    </div>
  </div>
</template>

<style scoped>
.msg {
  display: flex;
  gap: var(--sp-3);
  max-width: 820px;
}

.msg.user {
  margin-left: auto;
  flex-direction: row-reverse;
}

.msg-mark {
  flex: none;
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-sm);
  background: var(--bg-elevated);
  border: 1px solid var(--border);
}

.msg-mark svg {
  width: 22px;
  height: 22px;
}

.msg-content {
  min-width: 0;
  flex: 1;
}

.msg-text {
  font-size: var(--fs-md);
  line-height: var(--lh-loose);
  color: var(--text-primary);
  white-space: pre-wrap;
  word-break: break-word;
}

.msg-text.error {
  color: var(--danger);
}

.msg-text.pending {
  min-height: 22px;
}

/* 用户消息：紧凑气泡，右侧对齐 */
.msg.user .msg-content {
  flex: none;
  max-width: 78%;
  padding: var(--sp-3) var(--sp-4);
  background: var(--bg-elevated);
  border: 1px solid var(--border-hover);
  border-radius: var(--radius-lg);
}

.msg.user .msg-text {
  font-size: var(--fs-md);
  color: var(--text-primary);
}

.caret {
  display: inline-block;
  width: 7px;
  height: 15px;
  margin-left: 3px;
  vertical-align: -2px;
  background: var(--primary);
  animation: caret 1s steps(2, start) infinite;
}

@keyframes caret {
  0%,
  50% {
    opacity: 1;
  }
  51%,
  100% {
    opacity: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .caret {
    animation: none;
  }
}
</style>
