<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import type { ToolStep } from '@/api/types'

/** 工具调用步骤：把 AI 的动作显式画出来，让「它在干什么」可见 */
defineProps<{ steps: ToolStep[]; streaming?: boolean }>()

const TOOL_ICON: Record<string, string> = {
  searchResources: 'search',
  downloadResource: 'download',
  listLibrary: 'library',
  playEpisode: 'play',
  getDownloadStatus: 'signal',
}

function iconOf(name: string): string {
  return TOOL_ICON[name] ?? 'bolt'
}

function summarizeArgs(args?: Record<string, unknown>): string {
  if (!args) return ''
  const parts = Object.entries(args)
    .filter(([, value]) => value !== null && value !== undefined && value !== '')
    .map(([key, value]) => `${key}=${String(value)}`)
  return parts.slice(0, 3).join('  ')
}
</script>

<template>
  <ol class="steps">
    <li v-for="step in steps" :key="step.id" class="step" :class="step.status">
      <span class="step-rail">
        <span class="step-icon">
          <AppIcon :name="iconOf(step.name)" :size="13" />
        </span>
      </span>

      <div class="step-body">
        <div class="step-head">
          <span class="step-label">{{ step.label }}</span>
          <span v-if="step.status === 'running'" class="step-running">
            <span class="run-dot" />
            进行中
          </span>
          <span v-else-if="step.status === 'done'" class="step-done">
            <AppIcon name="check" :size="12" />
            完成
          </span>
        </div>

        <p v-if="summarizeArgs(step.args)" class="step-args">{{ summarizeArgs(step.args) }}</p>
        <p v-if="step.result" class="step-result">{{ step.result }}</p>
      </div>
    </li>
  </ol>
</template>

<style scoped>
.steps {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  margin-bottom: var(--sp-3);
  padding: var(--sp-3);
  background: var(--bg-sunken);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.step {
  display: grid;
  grid-template-columns: 24px 1fr;
  gap: var(--sp-3);
  position: relative;
}

/* 竖向连线：说明这些步骤是一次调用链里的先后动作 */
.step:not(:last-child) .step-rail::after {
  content: '';
  position: absolute;
  top: 22px;
  left: 11px;
  width: 1px;
  height: calc(100% + var(--sp-2) - 20px);
  background: var(--border-hover);
}

.step-rail {
  position: relative;
}

.step-icon {
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-hover);
  background: var(--bg-elevated);
  color: var(--text-secondary);
}

.step.running .step-icon {
  border-color: var(--primary-line);
  color: var(--primary);
}

.step.done .step-icon {
  border-color: rgba(45, 212, 191, 0.35);
  color: var(--accent);
}

.step-body {
  min-width: 0;
  padding-bottom: var(--sp-1);
}

.step-head {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
}

.step-label {
  font-size: var(--fs-base);
  color: var(--text-primary);
}

.step-running {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--fs-xs);
  color: var(--primary);
}

.run-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--primary);
  animation: run 1.2s var(--ease-out) infinite;
}

@keyframes run {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.3;
  }
}

@media (prefers-reduced-motion: reduce) {
  .run-dot {
    animation: none;
  }
}

.step-done {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-xs);
  color: var(--accent);
}

.step-args {
  margin-top: 3px;
  font-family: var(--font-mono);
  font-size: var(--fs-xs);
  color: var(--text-muted);
  word-break: break-all;
}

.step-result {
  margin-top: 3px;
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  line-height: var(--lh-normal);
}
</style>
