<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

/**
 * 404：用放映室的「片头引导片」作视觉——找不到片源时银幕上就是这个。
 * 比通用插画更贴题，也避免了一屏空白。
 */
const route = useRoute()

const attempted = computed(() => route.fullPath)

const SHORTCUTS = [
  { to: '/', icon: 'library', label: '番剧库', hint: '已入库的番剧' },
  { to: '/discover', icon: 'search', label: '发现资源', hint: '从 mikan 搜新番' },
  { to: '/downloads', icon: 'download', label: '下载管理', hint: '看任务进度' },
  { to: '/chat', icon: 'bolt', label: 'AI 助手', hint: '一句话找番' },
]
</script>

<template>
  <div class="page nf">
    <div class="nf-leader">
      <svg viewBox="0 0 200 200" fill="none" aria-hidden="true">
        <circle cx="100" cy="100" r="92" stroke="var(--border)" stroke-width="1.5" />
        <circle cx="100" cy="100" r="70" stroke="var(--border)" stroke-width="1.5" />
        <circle cx="100" cy="100" r="48" stroke="var(--border-hover)" stroke-width="1.5" />
        <path d="M100 8v26M100 166v26M8 100h26M166 100h26" stroke="var(--border-hover)" stroke-width="1.5" />
        <circle cx="100" cy="100" r="6" fill="var(--primary)" />
        <text
          class="leader-code"
          x="100"
          y="152"
          text-anchor="middle"
          fill="var(--text-muted)"
          font-size="15"
          font-family="var(--font-mono)"
        >
          404
        </text>
      </svg>
    </div>

    <h1 class="nf-title">这一格没有片源</h1>
    <p class="nf-desc">
      地址指向的页面不存在，或者对应的番剧已经被删掉了。检查一下链接有没有拼错，
      也可以直接回番剧库继续看。
    </p>

    <p class="nf-path">
      <span class="path-label">请求路径</span>
      <code>{{ attempted }}</code>
    </p>

    <div class="nf-actions">
      <RouterLink class="btn btn-primary" to="/">回到番剧库</RouterLink>
      <RouterLink class="btn" to="/discover">去找点新番</RouterLink>
    </div>

    <nav class="nf-shortcuts" aria-label="快捷入口">
      <RouterLink v-for="item in SHORTCUTS" :key="item.to" class="shortcut" :to="item.to">
        <span class="shortcut-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true">
            <circle cx="12" cy="12" r="8" />
          </svg>
        </span>
        <span class="shortcut-text">
          <span class="shortcut-label">{{ item.label }}</span>
          <span class="shortcut-hint">{{ item.hint }}</span>
        </span>
      </RouterLink>
    </nav>
  </div>
</template>

<style scoped>
.nf {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 100%;
  padding: var(--sp-8) var(--sp-6);
  text-align: center;
}

.nf-leader svg {
  width: 150px;
  height: 150px;
  opacity: 0.9;
}

.leader-code {
  letter-spacing: 0.24em;
}

.nf-title {
  margin-top: var(--sp-5);
  font-family: var(--font-display);
  font-size: var(--fs-3xl);
  font-weight: 600;
  letter-spacing: -0.02em;
}

.nf-desc {
  max-width: 46ch;
  margin-top: var(--sp-3);
  font-size: var(--fs-md);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
}

.nf-path {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-3);
  margin-top: var(--sp-4);
  padding: 6px var(--sp-3);
  background: var(--bg-sunken);
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  max-width: 100%;
}

.path-label {
  flex: none;
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.nf-path code {
  font-family: var(--font-mono);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  overflow-wrap: anywhere;
}

.nf-actions {
  display: flex;
  gap: var(--sp-3);
  margin-top: var(--sp-6);
  flex-wrap: wrap;
  justify-content: center;
}

.nf-shortcuts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(168px, 1fr));
  gap: var(--sp-2);
  width: 100%;
  max-width: 720px;
  margin-top: var(--sp-8);
  padding-top: var(--sp-6);
  border-top: 1px solid var(--border);
}

.shortcut {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  padding: var(--sp-3);
  border-radius: var(--radius);
  border: 1px solid transparent;
  text-align: left;
  transition: border-color var(--dur-fast) var(--ease-out), background var(--dur-fast) var(--ease-out);
}

.shortcut:hover {
  background: var(--bg-surface);
  border-color: var(--border);
}

.shortcut-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: var(--radius-sm);
  background: var(--bg-elevated);
  border: 1px solid var(--border);
  color: var(--text-muted);
}

.shortcut-icon svg {
  width: 16px;
  height: 16px;
}

.shortcut-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.shortcut-label {
  font-size: var(--fs-base);
  color: var(--text-primary);
}

.shortcut-hint {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}
</style>
