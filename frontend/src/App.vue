<script setup lang="ts">
import { onMounted } from 'vue'
import AppSidebar from '@/components/layout/AppSidebar.vue'
import DemoBanner from '@/components/layout/DemoBanner.vue'
import ToastHost from '@/components/ui/ToastHost.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import { useDownloadStore } from '@/stores/downloads'

const downloads = useDownloadStore()

onMounted(() => {
  // 侧栏的下载数量角标需要全局轮询，页面切换不中断
  downloads.startPolling()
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
