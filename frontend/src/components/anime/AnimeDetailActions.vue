<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import type { AnimeStatus, Episode } from '@/api/types'
import { ANIME_STATUS_TEXT, formatEpisode } from '@/utils/format'

/**
 * 详情页头版的操作区：播放、改状态、编辑、删除，以及观看进度条。
 * 单独拆出来是因为这一块的交互会随 episodes 变化，跟展示用的元信息不是一类东西。
 */
const props = defineProps<{
  status: AnimeStatus
  nextEpisode: Episode | null
  watched: number
  total: number
  progress: number
}>()

const emit = defineEmits<{
  (e: 'play', episode: Episode): void
  (e: 'status', status: AnimeStatus): void
  (e: 'edit'): void
  (e: 'remove'): void
}>()

const STATUSES: AnimeStatus[] = ['WATCHING', 'PLANNED', 'COMPLETED', 'PAUSED', 'DROPPED']

function playNext() {
  if (props.nextEpisode) emit('play', props.nextEpisode)
}
</script>

<template>
  <div class="detail-actions">
    <div class="actions-row">
      <button
        class="btn btn-primary btn-lg"
        type="button"
        :disabled="!props.nextEpisode"
        @click="playNext"
      >
        <AppIcon name="play" :size="16" />
        {{
          props.nextEpisode
            ? props.watched > 0
              ? `继续观看 第 ${formatEpisode(props.nextEpisode.episodeNo)} 话`
              : `开始观看 第 ${formatEpisode(props.nextEpisode.episodeNo)} 话`
            : '暂无可播放的剧集'
        }}
      </button>

      <select
        class="select status-select"
        :value="props.status"
        aria-label="修改观看状态"
        @change="emit('status', ($event.target as HTMLSelectElement).value as AnimeStatus)"
      >
        <option v-for="item in STATUSES" :key="item" :value="item">
          {{ ANIME_STATUS_TEXT[item] }}
        </option>
      </select>

      <button class="btn btn-icon" type="button" title="编辑番剧信息" @click="emit('edit')">
        <AppIcon name="settings" :size="16" />
      </button>
      <button
        class="btn btn-icon btn-danger"
        type="button"
        title="从番剧库移除"
        @click="emit('remove')"
      >
        <AppIcon name="trash" :size="16" />
      </button>
    </div>

    <div class="progress-row">
      <ProgressBar
        :value="props.progress"
        :tone="props.progress >= 1 ? 'accent' : 'primary'"
        :height="4"
        label="观看进度"
      />
      <span class="progress-text num">{{ props.watched }} / {{ props.total || '?' }} 集</span>
    </div>
  </div>
</template>

<style scoped>
.detail-actions {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  margin-top: var(--sp-2);
}

.actions-row {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  flex-wrap: wrap;
}

.status-select {
  width: 108px;
  height: 42px;
}

.progress-row {
  display: flex;
  align-items: center;
  gap: var(--sp-4);
  max-width: 560px;
}

.progress-text {
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  white-space: nowrap;
}
</style>
