<script setup lang="ts">
import { onMounted } from 'vue'
import AppSidebar from '@/components/layout/AppSidebar.vue'
import DemoBanner from '@/components/layout/DemoBanner.vue'
import ToastHost from '@/components/ui/ToastHost.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import { useDownloadStore } from '@/stores/downloads'

const downloads = useDownloadStore()

onMounted(() => {
  // 只查这一次：把侧栏「下载管理」的角标先填上，同时让 store 知道当前有没有任务在下载。
  // 之后要不要继续轮询由 store 自己判断 —— 真有任务在下载它会每 3 秒转一次，
  // 空闲时一次请求都不发。这里以前挂的是常驻轮询，不管你停在哪个页面每分钟都查 20 次。
  void downloads.refresh(true)
})
</script>

<template>
  <div class="shell">
    <AppSidebar />

    <div class="shell-main">
      <DemoBanner />

      <main class="shell-scroll" role="main">
        <RouterView v-slot="{ Component }">
          <Transition name="fade" mode="out-in">
            <component :is="Component" />
          </Transition>
        </RouterView>
      </main>
    </div>

    <ToastHost />
    <ConfirmDialog />
  </div>
</template>

<style scoped>
.shell {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--bg-base);
}

.shell-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.shell-scroll {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  scrollbar-gutter: stable;
}
</style>
