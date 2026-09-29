<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import { useUiStore } from '@/stores/ui'

/** 演示数据提示条：后端未连接时明确告知，不让用户误以为是真实数据 */
const ui = useUiStore()

const visible = computed(() => ui.demoActive && !ui.demoBannerDismissed)
</script>

<template>
  <Transition name="banner">
    <div v-if="visible" class="demo-banner">
      <span class="demo-icon"><AppIcon name="alert" :size="15" /></span>
      <p class="demo-text">
        <strong>演示数据模式</strong>
        <span class="demo-sep">·</span>
        未检测到后端服务（默认 localhost:8080），当前展示内置示例数据，界面与真实数据完全一致。
      </p>
      <div class="demo-actions">
        <RouterLink class="btn btn-sm" :to="{ name: 'settings' }">查看连接状态</RouterLink>
        <button class="btn btn-sm btn-ghost" type="button" @click="ui.demoBannerDismissed = true">
          知道了
        </button>
      </div>
    </div>
  </Transition>
</template>

<style scoped>
.demo-banner {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  padding: var(--sp-3) var(--sp-6);
  background: linear-gradient(90deg, rgba(245, 184, 65, 0.14), rgba(245, 184, 65, 0.04));
  border-bottom: 1px solid rgba(245, 184, 65, 0.28);
}

.demo-icon {
  color: var(--gold);
  display: grid;
  place-items: center;
}

.demo-text {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.demo-text strong {
  color: var(--gold);
  font-weight: 600;
}

.demo-sep {
  margin: 0 6px;
  color: var(--border-strong);
}

.demo-actions {
  display: flex;
  gap: var(--sp-2);
}

.banner-enter-active,
.banner-leave-active {
  transition: opacity var(--dur) var(--ease-out), transform var(--dur) var(--ease-out);
}

.banner-enter-from,
.banner-leave-to {
  opacity: 0;
  transform: translateY(-100%);
}
</style>
