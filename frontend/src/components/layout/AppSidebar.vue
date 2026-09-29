<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import { useUiStore } from '@/stores/ui'
import { useDownloadStore } from '@/stores/downloads'

/** 左侧导航轨：不是后台侧边栏，是放映室的操作台 */
const ui = useUiStore()
const downloads = useDownloadStore()
const route = useRoute()

interface NavItem {
  name: string
  label: string
  icon: string
  badge?: () => number
}

const primaryNav: NavItem[] = [
  { name: 'library', label: '番剧库', icon: 'library' },
  { name: 'discover', label: '发现资源', icon: 'discover' },
  {
    name: 'downloads',
    label: '下载管理',
    icon: 'download',
    badge: () => downloads.active.length,
  },
  { name: 'subscriptions', label: '订阅追番', icon: 'rss' },
  { name: 'chat', label: 'AI 助手', icon: 'sparkle' },
]

const utilityNav: NavItem[] = [{ name: 'settings', label: '设置', icon: 'settings' }]

const collapsed = computed(() => ui.railCollapsed)

function isActive(name: string): boolean {
  return route.name === name
}
</script>

<template>
  <aside class="rail" :class="{ collapsed }">
    <RouterLink class="rail-brand" :to="{ name: 'library' }" :title="collapsed ? '智能番剧库' : undefined">
      <svg class="brand-mark" viewBox="0 0 28 28" fill="none" aria-hidden="true">
        <rect x="0.75" y="0.75" width="26.5" height="26.5" rx="8" stroke="var(--border-hover)" />
        <circle cx="14" cy="14" r="6.4" fill="var(--primary)" />
        <circle cx="14" cy="14" r="2.5" fill="#0B0D12" />
        <circle cx="21.5" cy="7" r="2" fill="var(--accent)" />
      </svg>
      <span class="brand-text">
        <span class="brand-name">智能番剧库</span>
        <span class="brand-sub">深夜放映室</span>
      </span>
    </RouterLink>

    <nav class="rail-nav">
      <RouterLink
        v-for="item in primaryNav"
        :key="item.name"
        class="rail-item"
        :class="{ active: isActive(item.name) }"
        :to="{ name: item.name }"
        :title="collapsed ? item.label : undefined"
      >
        <span class="rail-icon">
          <AppIcon :name="item.icon" :size="18" />
        </span>
        <span class="rail-label">{{ item.label }}</span>
        <span v-if="item.badge && item.badge() > 0" class="rail-badge num">
          {{ item.badge() }}
        </span>
      </RouterLink>
    </nav>

    <div class="rail-foot">
      <RouterLink
        v-for="item in utilityNav"
        :key="item.name"
        class="rail-item"
        :class="{ active: isActive(item.name) }"
        :to="{ name: item.name }"
        :title="collapsed ? item.label : undefined"
      >
        <span class="rail-icon">
          <AppIcon :name="item.icon" :size="18" />
        </span>
        <span class="rail-label">{{ item.label }}</span>
      </RouterLink>

      <button class="rail-item rail-toggle" type="button" @click="ui.toggleRail()">
        <span class="rail-icon">
          <AppIcon name="panel-left" :size="18" />
        </span>
        <span class="rail-label">收起导航</span>
      </button>
    </div>
  </aside>
</template>

<style scoped>
.rail {
  position: relative;
  z-index: var(--z-rail);
  flex: none;
  width: var(--rail-w);
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--bg-rail);
  border-right: 1px solid var(--border);
  transition: width var(--dur) var(--ease-out);
}

.rail.collapsed {
  width: var(--rail-w-collapsed);
}

/* ---------------- 品牌 ---------------- */
.rail-brand {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  height: 64px;
  padding: 0 var(--sp-4);
  border-bottom: 1px solid var(--border);
  overflow: hidden;
}

.brand-mark {
  width: 28px;
  height: 28px;
  flex: none;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
  white-space: nowrap;
}

.brand-name {
  font-family: var(--font-display);
  font-size: var(--fs-md);
  font-weight: 600;
  letter-spacing: 0.02em;
}

.brand-sub {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.rail.collapsed .brand-text {
  opacity: 0;
  pointer-events: none;
}

/* ---------------- 导航项 ---------------- */
.rail-nav {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--sp-4) var(--sp-3);
  overflow-y: auto;
}

.rail-foot {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--sp-3);
  border-top: 1px solid var(--border);
}

.rail-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  height: 38px;
  padding: 0 var(--sp-3);
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  font-size: var(--fs-base);
  white-space: nowrap;
  transition: background var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.rail-item:hover {
  background: var(--bg-elevated);
  color: var(--text-primary);
}

/* 选中态：一条洋红边 + 一层自左向右衰减的光，说明「你在这里」 */
.rail-item.active {
  background: linear-gradient(90deg, var(--primary-soft), transparent 82%);
  color: var(--text-primary);
  font-weight: 500;
}

.rail-item.active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 8px;
  bottom: 8px;
  width: 2px;
  border-radius: var(--radius-pill);
  background: var(--primary);
  box-shadow: 0 0 12px 1px var(--primary-glow);
}

.rail-item.active .rail-icon {
  color: var(--primary);
}

.rail-icon {
  flex: none;
  display: grid;
  place-items: center;
  width: 18px;
}

.rail-label {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rail-badge {
  flex: none;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-pill);
  background: var(--primary);
  color: #fff;
  font-size: var(--fs-xs);
  font-weight: 600;
}

.rail-toggle {
  width: 100%;
  color: var(--text-muted);
}

.rail.collapsed .rail-item {
  justify-content: center;
  padding: 0;
}

.rail.collapsed .rail-label,
.rail.collapsed .rail-badge {
  display: none;
}

@media (max-width: 720px) {
  .rail {
    width: var(--rail-w-collapsed);
  }

  .rail .brand-text,
  .rail .rail-label,
  .rail .rail-badge {
    display: none;
  }

  .rail .rail-item {
    justify-content: center;
    padding: 0;
  }
}
</style>
