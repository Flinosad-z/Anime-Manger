<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import type { Subscription } from '@/api/types'
import { formatRelative } from '@/utils/format'

/** 一条订阅规则：左侧是「追什么」，右侧是「怎么追」 */
const props = defineProps<{ subscription: Subscription; checking: boolean }>()
const emit = defineEmits<{
  (e: 'toggle-enabled', value: boolean): void
  (e: 'toggle-auto', value: boolean): void
  (e: 'check'): void
  (e: 'edit'): void
  (e: 'remove'): void
}>()

/**
 * 字幕组的显示文案。
 *
 * 三种情况必须分开：有名字用名字；只填了 ID 又解析不到名字（mikan 不通时）就说 ID；
 * 没填 ID 才是「不限」。之前把「解析不到」也算成「不限字幕组」，
 * 于是订阅了「喵萌奶茶屋」的规则会显示成「不限字幕组」—— 这不是缺信息，是错信息。
 */
const subgroupLabel = computed(() => {
  const { subgroupName, subgroupId } = props.subscription
  if (subgroupName) return subgroupName
  if (subgroupId) return `字幕组 #${subgroupId}`
  return '不限字幕组'
})

const preferences = computed(() =>
  [subgroupLabel.value, props.subscription.resolutionPrefer, props.subscription.languagePrefer].filter(
    (v): v is string => Boolean(v),
  ),
)

const lastSeen = computed(() => {
  const hash = props.subscription.lastSeenHash
  return hash ? `${hash.slice(0, 8)}…` : '—'
})
</script>

<template>
  <article class="sub" :class="{ off: !props.subscription.enabled }">
    <div class="sub-main">
      <div class="sub-title-row">
        <RouterLink
          v-if="props.subscription.animeId"
          class="sub-title"
          :to="{ name: 'anime-detail', params: { id: props.subscription.animeId } }"
        >
          {{ props.subscription.animeTitle || `番剧 #${props.subscription.animeId}` }}
          <AppIcon name="chevron-right" :size="14" />
        </RouterLink>
        <h3 v-else class="sub-title plain">
          {{ props.subscription.animeTitle || '未关联番剧' }}
        </h3>

        <span v-if="!props.subscription.enabled" class="pill">已暂停</span>
        <span v-if="props.subscription.mikanBangumiId" class="pill num">
          mikan {{ props.subscription.mikanBangumiId }}
        </span>
      </div>

      <div class="sub-prefs">
        <span v-for="item in preferences" :key="item" class="pill pill-accent">{{ item }}</span>
        <span v-if="props.subscription.keyword" class="pill">
          <AppIcon name="search" :size="11" />
          {{ props.subscription.keyword }}
        </span>
      </div>

      <div class="sub-foot num">
        <span>上次检查 {{ formatRelative(props.subscription.lastCheckAt) }}</span>
        <span class="dot">·</span>
        <span>最近入库 {{ lastSeen }}</span>
      </div>
    </div>

    <div class="sub-side">
      <div class="sub-toggles">
        <ToggleSwitch
          :model-value="props.subscription.enabled"
          label="启用"
          @update:model-value="emit('toggle-enabled', $event)"
        />
        <ToggleSwitch
          :model-value="props.subscription.autoDownload"
          label="自动下载"
          :disabled="!props.subscription.enabled"
          @update:model-value="emit('toggle-auto', $event)"
        />
      </div>

      <div class="sub-actions">
        <button
          class="btn btn-sm"
          type="button"
          :disabled="props.checking || !props.subscription.enabled"
          @click="emit('check')"
        >
          <AppIcon name="refresh" :size="14" />
          {{ props.checking ? '检查中…' : '立即检查' }}
        </button>
        <button class="btn btn-sm btn-icon" type="button" title="编辑订阅" @click="emit('edit')">
          <AppIcon name="settings" :size="14" />
        </button>
        <button class="btn btn-sm btn-icon btn-danger" type="button" title="删除订阅" @click="emit('remove')">
          <AppIcon name="trash" :size="14" />
        </button>
      </div>
    </div>
  </article>
</template>

<style scoped>
.sub {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: var(--sp-4);
  padding: var(--sp-5);
  border-bottom: 1px solid var(--border);
}

.sub:last-child {
  border-bottom: none;
}

/* 暂停的订阅整体降一级，一眼能从列表里区分出来 */
.sub.off .sub-main {
  opacity: 0.55;
}

.sub-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.sub-title-row {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  flex-wrap: wrap;
}

.sub-title {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-lg);
  font-weight: 500;
  color: var(--text-primary);
  transition: color var(--dur-fast) var(--ease-out);
}

.sub-title:hover {
  color: var(--primary);
}

.sub-title :deep(.app-icon) {
  color: var(--text-muted);
}

.sub-title.plain {
  color: var(--text-secondary);
}

.sub-prefs {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  flex-wrap: wrap;
}

.sub-foot {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.dot {
  color: var(--border-strong);
}

.sub-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--sp-4);
}

.sub-toggles {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: var(--sp-2);
}

.sub-actions {
  display: flex;
  gap: var(--sp-2);
}

@media (max-width: 860px) {
  .sub {
    grid-template-columns: 1fr;
  }

  .sub-side {
    align-items: flex-start;
  }

  .sub-toggles {
    align-items: flex-start;
    flex-direction: row;
    gap: var(--sp-4);
  }
}
</style>
