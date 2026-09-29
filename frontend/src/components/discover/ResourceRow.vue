<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import { resourceApi, describeError } from '@/api'
import type { Resource } from '@/api/types'
import { useUiStore } from '@/stores/ui'
import { formatEpisodeRange, formatRelative } from '@/utils/format'

/** 搜索结果的一行：标题是主体，其余信息做成可扫读的标签 */
const props = defineProps<{ resource: Resource; index: number }>()
const emit = defineEmits<{ (e: 'download', resource: Resource): void }>()

const ui = useUiStore()
const copying = ref(false)

const episodeText = computed(() =>
  formatEpisodeRange(props.resource.episodeRange, props.resource.episodeNo),
)

const specs = computed(() =>
  [
    props.resource.resolution,
    props.resource.language ? `${props.resource.language}字幕` : '',
    props.resource.format,
  ].filter((v): v is string => Boolean(v)),
)

const sizeText = computed(() => props.resource.sizeText || '—')

async function copyMagnet() {
  copying.value = true
  try {
    const { magnet } = await resourceApi.magnet(props.resource.infoHash)
    if (!magnet) throw new Error('后端未返回磁力链接')
    await navigator.clipboard.writeText(magnet)
    ui.toast.success('磁力链接已复制', '可直接粘到 qBittorrent 里')
  } catch (error) {
    ui.toast.error('复制失败', describeError(error))
  } finally {
    copying.value = false
  }
}
</script>

<template>
  <article class="resource-row">
    <div class="row-index num">{{ String(props.index + 1).padStart(2, '0') }}</div>

    <div class="row-main">
      <h3 class="row-title">{{ props.resource.title }}</h3>

      <div class="row-tags">
        <span v-if="props.resource.subgroup" class="pill pill-primary">{{ props.resource.subgroup }}</span>
        <span class="pill">
          <AppIcon name="film" :size="11" />
          {{ episodeText }}
        </span>
        <span v-for="spec in specs" :key="spec" class="pill">{{ spec }}</span>
        <span v-if="props.resource.inLibrary" class="pill pill-accent">
          <AppIcon name="check" :size="11" />
          已入库
        </span>
      </div>
    </div>

    <div class="row-stats">
      <div class="stat-cell">
        <span class="stat-key">体积</span>
        <span class="stat-val num">{{ sizeText }}</span>
      </div>
      <div class="stat-cell">
        <span class="stat-key">发布</span>
        <span class="stat-val num">{{ formatRelative(props.resource.publishedAt) }}</span>
      </div>
    </div>

    <div class="row-actions">
      <button class="btn btn-primary btn-sm" type="button" @click="emit('download', props.resource)">
        <AppIcon name="download" :size="14" />
        下载
      </button>
      <button
        class="btn btn-sm btn-icon"
        type="button"
        title="复制磁力链接"
        :disabled="copying"
        @click="copyMagnet"
      >
        <AppIcon name="link" :size="14" />
      </button>
      <a
        v-if="props.resource.episodeUrl"
        class="btn btn-sm btn-icon"
        :href="props.resource.episodeUrl"
        target="_blank"
        rel="noopener noreferrer"
        title="在 mikan 打开"
      >
        <AppIcon name="external" :size="14" />
      </a>
    </div>
  </article>
</template>

<style scoped>
.resource-row {
  display: flex;
  align-items: center;
  gap: var(--sp-4);
  padding: var(--sp-4) var(--sp-4) var(--sp-4) var(--sp-3);
  border-bottom: 1px solid var(--border);
  transition: background var(--dur-fast) var(--ease-out);
}

.resource-row:last-child {
  border-bottom: none;
}

.resource-row:hover {
  background: rgba(255, 255, 255, 0.016);
}

/* 行号：这里是真正的序列（搜索结果排序），编号有信息含义 */
.row-index {
  flex: none;
  width: 26px;
  font-family: var(--font-display);
  font-size: var(--fs-sm);
  color: var(--text-muted);
  text-align: right;
}

.row-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.row-title {
  font-size: var(--fs-md);
  font-weight: 500;
  line-height: var(--lh-normal);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
}

.row-tags {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  flex-wrap: wrap;
}

.row-stats {
  flex: none;
  display: flex;
  gap: var(--sp-5);
  padding-right: var(--sp-2);
}

.stat-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  min-width: 74px;
}

.stat-key {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.stat-val {
  font-size: var(--fs-base);
  color: var(--text-primary);
  font-weight: 500;
}

.row-actions {
  flex: none;
  display: flex;
  align-items: center;
  gap: var(--sp-2);
}

@media (max-width: 1080px) {
  .row-stats {
    display: none;
  }
}

@media (max-width: 720px) {
  .row-index {
    display: none;
  }

  .resource-row {
    flex-wrap: wrap;
  }
}
</style>
