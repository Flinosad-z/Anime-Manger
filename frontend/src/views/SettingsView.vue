<script setup lang="ts">
import { onMounted, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import ConfigEcho from '@/components/settings/ConfigEcho.vue'
import DemoModePanel from '@/components/settings/DemoModePanel.vue'
import DependencyHealth from '@/components/settings/DependencyHealth.vue'
import PlayerStatusCard from '@/components/settings/PlayerStatusCard.vue'
import { describeError, playApi, systemApi } from '@/api'
import type { DemoMode } from '@/api'
import type { HealthItem, PlayStatus, SystemConfig } from '@/api/types'
import { formatRelative } from '@/utils/format'
import { useUiStore } from '@/stores/ui'

/** 设置页：所有内容都是只读回显，唯一的可写项是演示数据开关。 */
const ui = useUiStore()

const health = ref<HealthItem[]>([])
const healthLoading = ref(false)
const healthError = ref('')
const checkedAt = ref<number | null>(null)

const player = ref<PlayStatus | null>(null)
const playerError = ref('')

const config = ref<SystemConfig | null>(null)
const configError = ref('')

async function loadHealth() {
  healthLoading.value = true
  healthError.value = ''
  try {
    const data = await systemApi.health()
    health.value = data.items ?? []
    checkedAt.value = Date.now()
  } catch (error) {
    healthError.value = describeError(error)
    health.value = []
  } finally {
    healthLoading.value = false
  }
}

async function loadPlayer() {
  playerError.value = ''
  try {
    player.value = await playApi.status()
  } catch (error) {
    playerError.value = describeError(error)
    player.value = null
  }
}

async function loadConfig() {
  configError.value = ''
  try {
    config.value = await systemApi.config()
  } catch (error) {
    configError.value = describeError(error)
    config.value = null
  }
}

function reloadAll() {
  void loadHealth()
  void loadPlayer()
  void loadConfig()
}

function setDemoMode(mode: DemoMode) {
  ui.updateDemoMode(mode)
  const label = mode === 'auto' ? '自动' : mode === 'on' ? '始终开启' : '关闭'
  ui.pushToast(mode === 'off' ? 'info' : 'warn', `演示数据已设为「${label}」`, '切换后重新发起的请求按新设置执行')
}

onMounted(reloadAll)
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1 class="page-title">设置</h1>
        <p class="page-sub">
          连接状态与当前生效配置的回显，改配置要去改后端的配置文件
          <template v-if="checkedAt">
            <span class="dot-sep">·</span>
            检测于 {{ formatRelative(checkedAt) }}
          </template>
        </p>
      </div>
      <button class="btn" type="button" :disabled="healthLoading" @click="reloadAll">
        <AppIcon name="refresh" :size="15" />
        {{ healthLoading ? '检测中…' : '重新检测' }}
      </button>
    </header>

    <section class="block">
      <div class="section-title">依赖连接状态</div>
      <DependencyHealth
        :items="health"
        :loading="healthLoading"
        :error="healthError"
        @retry="loadHealth"
      />
    </section>

    <section class="block">
      <div class="section-title">播放器</div>
      <PlayerStatusCard :player="player" :error="playerError" />
    </section>

    <section class="block">
      <div class="section-title">演示数据</div>
      <DemoModePanel :mode="ui.demoMode" @update:mode="setDemoMode" />
    </section>

    <section class="block">
      <div class="section-title">当前生效配置</div>
      <ConfigEcho :config="config" :error="configError" @retry="loadConfig" />
    </section>
  </div>
</template>

<style scoped>
.block {
  margin-bottom: var(--sp-7);
}

.dot-sep {
  margin: 0 6px;
  color: var(--border-strong);
}
</style>
