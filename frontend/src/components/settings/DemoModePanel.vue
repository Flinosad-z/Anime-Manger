<script setup lang="ts">
import type { DemoMode } from '@/api'

/**
 * 演示数据开关。
 * 后端接口还没就绪时用它预览界面；「自动」是默认值——只有真的连不上后端才切过去，
 * 而且切换会在顶部挂一条提示，不会悄悄用假数据糊弄人。
 */
const props = defineProps<{ mode: DemoMode }>()
const emit = defineEmits<{ (e: 'update:mode', mode: DemoMode): void }>()

const OPTIONS: Array<{ value: DemoMode; label: string; hint: string }> = [
  { value: 'auto', label: '自动', hint: '连不上后端时自动使用示例数据' },
  { value: 'on', label: '始终开启', hint: '总是显示内置示例数据' },
  { value: 'off', label: '关闭', hint: '只使用真实接口' },
]
</script>

<template>
  <div class="demo-panel">
    <div class="demo-options">
      <button
        v-for="option in OPTIONS"
        :key="option.value"
        class="demo-option"
        :class="{ active: props.mode === option.value }"
        type="button"
        @click="emit('update:mode', option.value)"
      >
        <span class="option-radio" />
        <span class="option-text">
          <span class="option-label">{{ option.label }}</span>
          <span class="option-hint">{{ option.hint }}</span>
        </span>
      </button>
    </div>

    <p class="demo-note">
      演示数据与真实接口走完全相同的响应解包逻辑，所以关掉开关之后不需要改任何代码。
      当前处于{{ props.mode === 'off' ? '关闭' : '开启' }}状态。
    </p>
  </div>
</template>

<style scoped>
.demo-panel {
  padding: var(--sp-5);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.demo-options {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: var(--sp-3);
}

.demo-option {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-3);
  padding: var(--sp-3) var(--sp-4);
  text-align: left;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  transition: all var(--dur-fast) var(--ease-out);
}

.demo-option:hover {
  border-color: var(--border-hover);
}

.demo-option.active {
  border-color: var(--primary-line);
  background: var(--primary-soft);
}

.option-radio {
  flex: none;
  width: 14px;
  height: 14px;
  margin-top: 3px;
  border-radius: 50%;
  border: 1.5px solid var(--border-strong);
  transition: all var(--dur-fast) var(--ease-out);
}

.demo-option.active .option-radio {
  border-color: var(--primary);
  border-width: 4px;
}

.option-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.option-label {
  font-size: var(--fs-md);
  color: var(--text-primary);
}

.option-hint {
  font-size: var(--fs-xs);
  color: var(--text-muted);
  line-height: var(--lh-normal);
}

.demo-note {
  margin-top: var(--sp-4);
  padding-top: var(--sp-4);
  border-top: 1px solid var(--border);
  font-size: var(--fs-sm);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
  max-width: 72ch;
}
</style>
