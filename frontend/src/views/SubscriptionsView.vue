<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import SubscriptionCard from '@/components/subscription/SubscriptionCard.vue'
import SubscriptionFormModal from '@/components/subscription/SubscriptionFormModal.vue'
import { describeError, subscriptionApi } from '@/api'
import type { Subscription } from '@/api/types'
import { useUiStore } from '@/stores/ui'

const ui = useUiStore()

const items = ref<Subscription[]>([])
const loading = ref(false)
const errorText = ref('')
const checkingId = ref<number | null>(null)
const formOpen = ref(false)
const editing = ref<Subscription | null>(null)

const enabledCount = computed(() => items.value.filter((s) => s.enabled).length)
const autoCount = computed(
  () => items.value.filter((s) => s.enabled && s.autoDownload).length,
)

async function load() {
  loading.value = true
  errorText.value = ''
  try {
    items.value = await subscriptionApi.list()
  } catch (error) {
    errorText.value = describeError(error)
    items.value = []
  } finally {
    loading.value = false
  }
}

onMounted(load)

function openCreate() {
  editing.value = null
  formOpen.value = true
}

function openEdit(item: Subscription) {
  editing.value = item
  formOpen.value = true
}

async function toggleEnabled(item: Subscription, value: boolean) {
  try {
    await subscriptionApi.update(item.id, { enabled: value })
    item.enabled = value
    ui.toast.info(value ? '已启用这条订阅' : '已暂停这条订阅', item.animeTitle ?? undefined)
  } catch (error) {
    ui.toast.error('更新失败', describeError(error))
  }
}

async function toggleAuto(item: Subscription, value: boolean) {
  try {
    await subscriptionApi.update(item.id, { autoDownload: value })
    item.autoDownload = value
  } catch (error) {
    ui.toast.error('更新失败', describeError(error))
  }
}

async function check(item: Subscription) {
  checkingId.value = item.id
  try {
    const result = await subscriptionApi.check(item.id)
    if (result.submitted > 0) {
      ui.toast.success(result.message || '已自动提交下载', `发现 ${result.found} 个新资源`)
    } else if (result.found > 0) {
      ui.toast.info('发现新资源，但未开启自动下载', `共 ${result.found} 个，去发现资源手动挑一个`)
    } else {
      ui.toast.info('暂时没有新集', item.animeTitle ?? undefined)
    }
    await load()
  } catch (error) {
    ui.toast.error('检查失败', describeError(error))
  } finally {
    checkingId.value = null
  }
}

async function remove(item: Subscription) {
  const ok = await ui.confirm({
    title: '删除这条订阅？',
    message: `删除后不会再自动检查《${item.animeTitle ?? '该番剧'}》的新集，已下载的文件不受影响。`,
    confirmText: '删除订阅',
    danger: true,
  })
  if (!ok) return
  try {
    await subscriptionApi.remove(item.id)
    items.value = items.value.filter((s) => s.id !== item.id)
    ui.toast.success('订阅已删除')
  } catch (error) {
    ui.toast.error('删除失败', describeError(error))
  }
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1 class="page-title">订阅追番</h1>
        <p class="page-sub">
          <template v-if="items.length">
            共 <span class="num">{{ items.length }}</span> 条规则
            <span class="dot-sep">·</span>
            启用 <span class="num">{{ enabledCount }}</span> 条
            <span class="dot-sep">·</span>
            自动下载 <span class="num">{{ autoCount }}</span> 条
          </template>
          <template v-else>让新集自己送上门</template>
        </p>
      </div>
      <button class="btn btn-primary" type="button" @click="openCreate">
        <AppIcon name="plus" :size="15" />
        新建订阅
      </button>
    </header>

    <!-- 工作方式：这是真正的先后步骤，所以用编号 -->
    <section class="howto">
      <div class="howto-step">
        <span class="step-no num">1</span>
        <div>
          <p class="step-title">按计划拉取 RSS</p>
          <p class="step-desc">后端每 6 小时访问一次 mikan，抓取你订阅番组的最新资源。</p>
        </div>
      </div>
      <div class="howto-step">
        <span class="step-no num">2</span>
        <div>
          <p class="step-title">按偏好匹配</p>
          <p class="step-desc">标题里同时命中所选字幕组、分辨率与关键词的条目才会被选中。</p>
        </div>
      </div>
      <div class="howto-step">
        <span class="step-no num">3</span>
        <div>
          <p class="step-title">自动提交下载</p>
          <p class="step-desc">开启自动下载后直接交给 qBittorrent，下载完成自动登记到剧集。</p>
        </div>
      </div>
    </section>

    <!-- 骨架 -->
    <div v-if="loading && !items.length" class="sub-panel">
      <div v-for="i in 3" :key="i" class="sub-skeleton">
        <SkeletonBlock height="20px" width="220px" />
        <SkeletonBlock height="20px" width="300px" />
        <SkeletonBlock height="12px" width="180px" />
      </div>
    </div>

    <!-- 出错 -->
    <EmptyState v-else-if="errorText && !items.length" title="没能读到订阅列表" :description="errorText">
      <button class="btn btn-primary" type="button" @click="load">
        <AppIcon name="refresh" :size="15" />
        重试
      </button>
    </EmptyState>

    <!-- 空状态 -->
    <EmptyState
      v-else-if="!items.length"
      title="还没有订阅任何番剧"
      description="建一条规则，告诉后端你追哪部番、接受哪个字幕组和分辨率，新集一出就会自动排上队。"
    >
      <button class="btn btn-primary" type="button" @click="openCreate">
        <AppIcon name="plus" :size="15" />
        新建订阅
      </button>
    </EmptyState>

    <div v-else class="sub-panel">
      <SubscriptionCard
        v-for="item in items"
        :key="item.id"
        :subscription="item"
        :checking="checkingId === item.id"
        @toggle-enabled="toggleEnabled(item, $event)"
        @toggle-auto="toggleAuto(item, $event)"
        @check="check(item)"
        @edit="openEdit(item)"
        @remove="remove(item)"
      />
    </div>

    <SubscriptionFormModal
      :open="formOpen"
      :subscription="editing"
      @close="formOpen = false"
      @saved="load"
    />
  </div>
</template>

<style scoped>
.howto {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--sp-5);
  padding: var(--sp-5);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  margin-bottom: var(--sp-6);
}

.howto-step {
  display: flex;
  gap: var(--sp-3);
  min-width: 0;
}

.step-no {
  flex: none;
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 1px solid var(--primary-line);
  color: var(--primary);
  font-size: var(--fs-sm);
  font-weight: 600;
}

.step-title {
  font-size: var(--fs-md);
  font-weight: 500;
  color: var(--text-primary);
  margin-bottom: 4px;
}

.step-desc {
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  color: var(--text-secondary);
}

.sub-panel {
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  overflow: hidden;
}

.sub-skeleton {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-5);
  border-bottom: 1px solid var(--border);
}

.dot-sep {
  margin: 0 6px;
  color: var(--border-strong);
}

@media (max-width: 900px) {
  .howto {
    grid-template-columns: 1fr;
    gap: var(--sp-4);
  }
}
</style>
