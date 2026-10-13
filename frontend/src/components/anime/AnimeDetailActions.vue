<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import type { AnimeStatus, Episode, PlaybackMode } from '@/api/types'
import { ANIME_STATUS_TEXT, formatEpisode } from '@/utils/format'
import { PLAYBACK_METHODS, containerHint, playbackModeOf } from '@/utils/playback'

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
  (e: 'play', episode: Episode, mode: PlaybackMode): void
  (e: 'status', status: AnimeStatus): void
  (e: 'edit'): void
  (e: 'remove'): void
}>()

const STATUSES: AnimeStatus[] = ['WATCHING', 'PLANNED', 'COMPLETED', 'PAUSED', 'DROPPED']

const menuOpen = ref(false)

/** 当前这一集的默认方式；没有可播的集时不给默认值，主按键本来就是禁用的 */
const defaultMode = computed<PlaybackMode | null>(() =>
  props.nextEpisode ? playbackModeOf(props.nextEpisode) : null,
)
const hint = computed(() => (props.nextEpisode ? containerHint(props.nextEpisode) : ''))

function playNext() {
  if (props.nextEpisode && defaultMode.value) emit('play', props.nextEpisode, defaultMode.value)
}

function playAs(mode: PlaybackMode) {
  menuOpen.value = false
  if (props.nextEpisode) emit('play', props.nextEpisode, mode)
}
</script>

<template>
  <div class="detail-actions">
    <div class="actions-row">
      <div class="play-split">
        <button
          class="btn btn-primary btn-lg play-main"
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
        <button
          class="btn btn-primary btn-lg play-toggle"
          type="button"
          :disabled="!props.nextEpisode"
          :aria-expanded="menuOpen"
          aria-label="选择播放方式"
          @click="menuOpen = !menuOpen"
        >
          <AppIcon name="chevron-down" :size="16" />
        </button>

        <div v-if="menuOpen" class="play-menu">
          <!-- 点空白处关掉：用一个铺满的透明层，不挂 document 监听，
               组件卸载时不会有残留的 listener -->
          <div class="play-menu-backdrop" @click="menuOpen = false" />
          <ul class="play-menu-list" role="menu">
            <li v-for="method in PLAYBACK_METHODS" :key="method.mode">
              <button class="play-menu-item" type="button" role="menuitem" @click="playAs(method.mode)">
                <AppIcon :name="method.icon" :size="15" />
                <span class="play-menu-label">
                  {{ method.label }}
                  <em v-if="method.mode === 'browser' && hint" class="play-menu-hint">{{ hint }}</em>
                </span>
                <AppIcon v-if="method.mode === defaultMode" name="check" :size="15" />
                <span v-else class="play-menu-gap" />
              </button>
            </li>
          </ul>
          <p v-if="props.nextEpisode?.playbackReason" class="play-menu-reason">
            {{ props.nextEpisode.playbackReason }}
          </p>
        </div>
      </div>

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

.play-split {
  position: relative;
  display: flex;
  align-items: stretch;
}

/* 主按键与箭头拼成一个视觉上的整体：中间那条缝是刻意留的分隔 */
.play-main {
  border-top-right-radius: 0;
  border-bottom-right-radius: 0;
}

.play-toggle {
  padding-inline: var(--sp-3);
  border-top-left-radius: 0;
  border-bottom-left-radius: 0;
  border-left: 1px solid rgba(255, 255, 255, 0.22);
}

.play-menu {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  z-index: 30;
}

.play-menu-backdrop {
  position: fixed;
  inset: 0;
}

.play-menu-list {
  position: relative;
  min-width: 268px;
  padding: var(--sp-2);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  box-shadow: 0 18px 40px -18px rgba(0, 0, 0, 0.7);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.play-menu-item {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  width: 100%;
  padding: 9px var(--sp-3);
  border-radius: calc(var(--radius) - 4px);
  color: var(--text-primary);
  font-size: var(--fs-md);
  text-align: left;
}

.play-menu-item:hover {
  background: var(--bg-elevated);
}

.play-menu-label {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

/* 提示只是让人心里有数，不参与判定，所以压得比正文轻 */
.play-menu-hint {
  font-style: normal;
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.play-menu-gap {
  width: 15px;
}

.play-menu-reason {
  position: relative;
  margin-top: var(--sp-2);
  padding: var(--sp-2) var(--sp-3);
  border-top: 1px solid var(--border);
  font-size: var(--fs-xs);
  line-height: var(--lh-normal);
  color: var(--text-muted);
}
</style>
