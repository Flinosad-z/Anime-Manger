<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import StatusPill from '@/components/ui/StatusPill.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import { downloadApi, describeError } from '@/api'
import type { DownloadTask, TorrentFile } from '@/api/types'
import {
  formatBytes,
  formatEta,
  formatPercent,
  formatSpeed,
  torrentStateText,
} from '@/utils/format'
import { downloadCompleted, torrentStateTone } from '@/utils/status'
import { useUiStore } from '@/stores/ui'

/** 下载任务行：进度是主体，其余信息按可扫读排列 */
const props = defineProps<{ task: DownloadTask }>()
const emit = defineEmits<{
  (e: 'sync', task: DownloadTask): void
  (e: 'classify', task: DownloadTask): void
  (e: 'remove', task: DownloadTask): void
}>()

const ui = useUiStore()
const expanded = ref(false)
const files = ref<TorrentFile[]>([])
const filesLoading = ref(false)

const done = computed(() => downloadCompleted(props.task.state))
const stateText = computed(() => torrentStateText(props.task.state, props.task.stateText))
const tone = computed(() => torrentStateTone(props.task.state))
const downloading = computed(() => props.task.state === 'downloading' || props.task.state === 'metaDL')

const sizeLine = computed(() => {
  const total = props.task.sizeBytes ?? 0
  const got = props.task.downloadedBytes ?? Math.round(total * props.task.progress)
  return `${formatBytes(got)} / ${formatBytes(total)}`
})

async function toggleFiles() {
  expanded.value = !expanded.value
  if (!expanded.value || files.value.length) return
  filesLoading.value = true
  try {
    const detail = await downloadApi.detail(props.task.torrentHash)
    files.value = detail.files ?? []
  } catch (error) {
    ui.toast.error('读取文件列表失败', describeError(error))
  } finally {
    filesLoading.value = false
  }
}
</script>

<template>
  <article class="task" :class="{ done }">
    <div class="task-main">
      <div class="task-head">
        <StatusPill :label="stateText" :tone="tone" dot :pulse="downloading" />
        <span v-if="props.task.imported" class="pill pill-accent">
          <AppIcon name="check" :size="11" />
          已入库
        </span>
        <!-- 没归属的任务在库里等于不存在：后端要求先有番剧才登记文件 -->
        <span v-if="!props.task.animeId" class="pill pill-gold">
          <AppIcon name="info" :size="11" />
          未归类
        </span>
        <span v-else class="pill">已关联番剧</span>
      </div>

      <h3 class="task-name clamp-2">{{ props.task.name }}</h3>

      <p v-if="!props.task.animeId" class="task-hint">
        还没归到任何番剧，所以文件一集都不会入库 —— 点「归类」选一部番剧（或当场新建）即可。
      </p>

      <div class="task-progress">
        <ProgressBar :value="props.task.progress" :tone="done ? 'accent' : 'primary'" :height="5" />
        <span class="task-percent num">{{ formatPercent(props.task.progress, 1) }}</span>
      </div>

      <div class="task-stats num">
        <span class="stat">
          <AppIcon name="drive" :size="12" />
          {{ sizeLine }}
        </span>
        <span class="stat">
          <AppIcon name="zap" :size="12" />
          {{ downloading ? formatSpeed(props.task.downloadSpeed) : '—' }}
        </span>
        <span class="stat">
          <AppIcon name="hourglass" :size="12" />
          {{ downloading ? formatEta(props.task.eta) : '—' }}
        </span>
      </div>

      <p v-if="props.task.contentPath" class="task-path truncate" :title="props.task.contentPath">
        {{ props.task.contentPath }}
      </p>
    </div>

    <div class="task-actions">
      <button class="btn btn-sm" type="button" @click="toggleFiles">
        <AppIcon :name="expanded ? 'chevron-down' : 'chevron-right'" :size="14" />
        {{ expanded ? '收起文件' : '文件列表' }}
      </button>
      <!-- 未归类时「同步入库」必然什么都不做，与其给一个点了没反应的按钮，不如换成该做的那件事 -->
      <button
        v-if="!props.task.animeId"
        class="btn btn-sm btn-primary"
        type="button"
        title="先归到一部番剧下，文件才会登记成剧集"
        @click="emit('classify', props.task)"
      >
        <AppIcon name="info" :size="14" />
        归类
      </button>
      <button
        v-else
        class="btn btn-sm"
        type="button"
        :disabled="!done"
        :title="done ? '把下载完成的文件登记到剧集表' : '下载完成后才能同步'"
        @click="emit('sync', props.task)"
      >
        <AppIcon name="refresh" :size="14" />
        同步入库
      </button>
      <button class="btn btn-sm btn-icon btn-danger" type="button" title="删除任务" @click="emit('remove', props.task)">
        <AppIcon name="trash" :size="14" />
      </button>
    </div>

    <div v-if="expanded" class="task-files">
      <div v-if="filesLoading" class="file-skeletons">
        <SkeletonBlock v-for="i in 3" :key="i" height="14px" />
      </div>
      <p v-else-if="!files.length" class="files-empty">
        后端没有返回文件列表，可能是种子还在获取元数据。
      </p>
      <ul v-else class="file-list">
        <li v-for="file in files" :key="file.index" class="file-item">
          <span class="file-name truncate" :title="file.name">{{ file.name }}</span>
          <span class="file-size num">{{ formatBytes(file.size) }}</span>
          <span class="file-progress num">{{ formatPercent(file.progress, 0) }}</span>
        </li>
      </ul>
    </div>
  </article>
</template>

<style scoped>
.task {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: var(--sp-3) var(--sp-5);
  padding: var(--sp-5);
  border-bottom: 1px solid var(--border);
}

.task:last-child {
  border-bottom: none;
}

.task-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.task-head {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
}

.task-name {
  font-size: var(--fs-md);
  font-weight: 500;
  line-height: var(--lh-normal);
  color: var(--text-primary);
}

.task.done .task-name {
  color: var(--text-secondary);
}

.task-hint {
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  color: var(--gold);
}

.task-progress {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
}

.task-percent {
  flex: none;
  width: 52px;
  text-align: right;
  font-size: var(--fs-base);
  font-weight: 600;
  color: var(--text-primary);
}

.task-stats {
  display: flex;
  align-items: center;
  gap: var(--sp-5);
  flex-wrap: wrap;
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.stat {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.task-path {
  font-family: var(--font-mono);
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.task-actions {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-2);
}

.task-files {
  grid-column: 1 / -1;
  margin-top: var(--sp-2);
  padding: var(--sp-3);
  background: var(--bg-sunken);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.file-skeletons {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.files-empty {
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.file-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 220px;
  overflow-y: auto;
}

.file-item {
  display: grid;
  grid-template-columns: 1fr 90px 56px;
  gap: var(--sp-3);
  align-items: center;
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.file-name {
  font-family: var(--font-mono);
  font-size: var(--fs-xs);
}

.file-size,
.file-progress {
  text-align: right;
  color: var(--text-muted);
}

@media (max-width: 860px) {
  .task {
    grid-template-columns: 1fr;
  }

  .task-actions {
    flex-wrap: wrap;
  }
}
</style>
