<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import type { Episode } from '@/api/types'
import { formatBytes, formatEpisode, formatProgressText } from '@/utils/format'

/**
 * 选集格子。状态是这个格子的主要信息：
 * 可播放 / 下载中 / 未下载 / 已看，用边框与角标区分，而不是靠颜色堆砌。
 */
const props = defineProps<{ episode: Episode; active?: boolean }>()
const emit = defineEmits<{
  (e: 'play', episode: Episode): void
  (e: 'toggle-watched', episode: Episode): void
}>()

const playable = computed(() => props.episode.status === 'READY')
const partial = computed(() => {
  const { progressSeconds, durationSeconds, watched } = props.episode
  if (watched || !progressSeconds) return 0
  if (!durationSeconds) return 0.5
  return Math.min(1, progressSeconds / durationSeconds)
})

const detail = computed(() => {
  if (props.episode.status === 'READY') {
    const size = formatBytes(props.episode.fileSize)
    const progress = formatProgressText(props.episode.progressSeconds, props.episode.durationSeconds)
    return progress === '未开始' ? size : `${size} · ${progress}`
  }
  if (props.episode.status === 'DOWNLOADING') return '正在下载'
  if (props.episode.status === 'ERROR') return '文件异常'
  return '未下载'
})

function onClick() {
  if (playable.value) {
    emit('play', props.episode)
  }
}
</script>

<template>
  <div
    class="episode-cell"
    :class="[`st-${props.episode.status.toLowerCase()}`, { watched: props.episode.watched, active: props.active }]"
    role="button"
    :tabindex="playable ? 0 : -1"
    :aria-disabled="!playable"
    :title="`第 ${formatEpisode(props.episode.episodeNo)} 话 · ${detail}`"
    @click="onClick"
    @keydown.enter.space.prevent="onClick"
  >
    <span class="cell-top">
      <span class="cell-no num">{{ formatEpisode(props.episode.episodeNo) }}</span>
      <span class="cell-mark">
        <AppIcon v-if="props.episode.watched" name="check" :size="12" />
        <AppIcon v-else-if="props.episode.status === 'DOWNLOADING'" name="download" :size="12" />
        <AppIcon v-else-if="props.episode.status === 'ERROR'" name="alert" :size="12" />
        <AppIcon v-else-if="playable" name="play" :size="12" />
      </span>
    </span>

    <span class="cell-detail num">{{ detail }}</span>

    <span v-if="partial > 0" class="cell-progress">
      <ProgressBar :value="partial" :height="2" tone="gold" />
    </span>

    <button
      class="cell-toggle"
      type="button"
      :title="props.episode.watched ? '标记为未看' : '标记为已看'"
      @click.stop="emit('toggle-watched', props.episode)"
    >
      <AppIcon :name="props.episode.watched ? 'x-circle' : 'check-circle'" :size="13" />
    </button>
  </div>
</template>

<style scoped>
.episode-cell {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: var(--sp-2);
  min-height: 76px;
  padding: var(--sp-3);
  text-align: left;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--bg-surface);
  cursor: not-allowed;
  transition: border-color var(--dur-fast) var(--ease-out),
    background var(--dur-fast) var(--ease-out), transform var(--dur-fast) var(--ease-out);
}

.st-ready {
  cursor: pointer;
}

.cell-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--sp-2);
}

.cell-no {
  font-family: var(--font-display);
  font-size: var(--fs-xl);
  font-weight: 500;
  line-height: 1;
  color: var(--text-primary);
  letter-spacing: -0.01em;
}

.cell-mark {
  color: var(--text-muted);
  display: grid;
  place-items: center;
  height: 16px;
}

.cell-detail {
  font-size: var(--fs-xs);
  color: var(--text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cell-progress {
  display: block;
}

/* 已看：整格退到背景里 */
.episode-cell.watched {
  background: var(--bg-sunken);
}

.episode-cell.watched .cell-no {
  color: var(--text-secondary);
}

.episode-cell.watched .cell-mark {
  color: var(--accent);
}

/* 可播放：主操作，悬浮时给出明确的「可以点」 */
.st-ready:not(.watched):hover,
.st-ready:not(.watched):focus-visible {
  border-color: var(--primary-line);
  background: var(--bg-elevated);
  transform: translateY(-2px);
}

.st-ready:not(.watched):hover .cell-mark {
  color: var(--primary);
}

.st-downloading {
  border-color: var(--primary-line);
  background: linear-gradient(180deg, var(--primary-soft), transparent 70%), var(--bg-surface);
}

.st-downloading .cell-mark {
  color: var(--primary);
}

.st-downloading .cell-detail {
  color: #ff8aa8;
}

/* 未下载：虚线且不可点，明确区别于「可播放」 */
.st-missing {
  border-style: dashed;
  background: transparent;
}

.st-missing .cell-no {
  color: var(--text-muted);
}

.st-error {
  border-color: rgba(239, 68, 68, 0.4);
}

.st-error .cell-mark {
  color: var(--danger);
}

.cell-toggle {
  position: absolute;
  right: var(--sp-2);
  bottom: var(--sp-2);
  color: var(--text-muted);
  opacity: 0;
  transition: opacity var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.episode-cell:hover .cell-toggle,
.episode-cell:focus-within .cell-toggle {
  opacity: 1;
}

.cell-toggle:hover {
  color: var(--accent);
}
</style>
