<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'

/** 输入区：Enter 发送，Shift+Enter 换行，生成中可中断 */
const props = defineProps<{ streaming: boolean }>()
const emit = defineEmits<{
  (e: 'send', text: string): void
  (e: 'stop'): void
}>()

const text = ref('')
const box = ref<HTMLTextAreaElement | null>(null)

function autoGrow() {
  const el = box.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 168)}px`
}

watch(text, () => nextTick(autoGrow))

function submit() {
  const value = text.value.trim()
  if (!value || props.streaming) return
  emit('send', value)
  text.value = ''
  nextTick(autoGrow)
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    submit()
  }
}

defineExpose({ focus: () => box.value?.focus() })
</script>

<template>
  <div class="composer">
    <div class="composer-box">
      <textarea
        ref="box"
        v-model="text"
        class="composer-input"
        rows="1"
        placeholder="帮我把芙莉莲第 12 集下了 / 我现在有哪些番在看 / 播放夏日重现第 18 集"
        @keydown="onKeydown"
      />

      <div class="composer-foot">
        <span class="composer-hint">
          Enter 发送
          <span class="dot">·</span>
          Shift + Enter 换行
        </span>

        <button v-if="props.streaming" class="btn btn-sm" type="button" @click="emit('stop')">
          <AppIcon name="stop" :size="13" />
          停止生成
        </button>
        <button
          v-else
          class="btn btn-primary btn-sm"
          type="button"
          :disabled="!text.trim()"
          @click="submit"
        >
          <AppIcon name="send" :size="14" />
          发送
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.composer {
  position: sticky;
  bottom: 0;
  padding: var(--sp-4) var(--sp-6) var(--sp-5);
  background: linear-gradient(180deg, rgba(11, 13, 18, 0), var(--bg-base) 38%);
}

.composer-box {
  max-width: 820px;
  margin: 0 auto;
  padding: var(--sp-3);
  background: var(--bg-surface);
  border: 1px solid var(--border-hover);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow);
  transition: border-color var(--dur-fast) var(--ease-out), box-shadow var(--dur-fast) var(--ease-out);
}

.composer-box:focus-within {
  border-color: var(--primary-line);
  box-shadow: 0 0 0 3px var(--primary-soft), var(--shadow);
}

.composer-input {
  display: block;
  width: 100%;
  max-height: 168px;
  padding: var(--sp-2);
  background: transparent;
  color: var(--text-primary);
  font-size: var(--fs-md);
  line-height: var(--lh-normal);
  resize: none;
  outline: none;
}

.composer-input::placeholder {
  color: var(--text-muted);
}

.composer-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-3);
  padding: var(--sp-1) var(--sp-2) 0;
}

.composer-hint {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.dot {
  margin: 0 4px;
  color: var(--border-strong);
}

@media (max-width: 720px) {
  .composer {
    padding: var(--sp-3) var(--sp-4) var(--sp-4);
  }
}
</style>
