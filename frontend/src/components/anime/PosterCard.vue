<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import PosterFrame from '@/components/ui/PosterFrame.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import StatusPill from '@/components/ui/StatusPill.vue'
import { ANIME_STATUS_TEXT } from '@/utils/format'
import { ANIME_STATUS_TONE } from '@/utils/status'
import type { Anime } from '@/api/types'

/**
 * 海报卡：海报墙的最小单元。
 * 悬浮时只有两件事发生——卡片微微抬起，封面浮出一层由下往上的暗幕，
 * 其余信息保持静止，避免整页都在动。
 */
const props = defineProps<{ anime: Anime }>()

const emit = defineEmits<{
  (e: 'open', anime: Anime): void
  (e: 'play', anime: Anime): void
}>()

const totalEpisodes = computed(() => props.anime.episodeCount || props.anime.totalEpisodes || 0)
const watched = computed(() => props.anime.watchedCount ?? 0)
const progress = computed(() => (totalEpisodes.value ? watched.value / totalEpisodes.value : 0))
const finished = computed(() => props.anime.status === 'COMPLETED' || isAllWatched())
const rating = computed(() => props.anime.rating ?? null)
const tags = computed(() =>
  (props.anime.tags ?? '')
    .split(/[,，]/)
    .map((t) => t.trim())
    .filter(Boolean)
    .slice(0, 2),
)

function isAllWatched(): boolean {
  return totalEpisodes.value > 0 && watched.value >= totalEpisodes.value
}

const progressLabel = computed(() =>
  totalEpisodes.value ? `${watched.value} / ${totalEpisodes.value} 集` : '集数待补充',
)
</script>

<template>
  <article class="poster-card" :class="{ finished }" tabindex="0" @click="emit('open', anime)" @keydown.enter="emit('open', anime)">
    <div class="poster-shell">
      <PosterFrame
        :src="anime.coverUrl"
        :title="anime.title"
        :eager="false"
        class="poster-art"
      />

      <!-- 顶部角标：评分与状态 -->
      <div class="poster-badges">
        <span v-if="rating" class="badge-rating num">
          <AppIcon name="star" :size="11" />
          {{ rating.toFixed(1) }}
        </span>
        <StatusPill
          v-if="anime.status !== 'WATCHING'"
          class="badge-status"
          :label="ANIME_STATUS_TEXT[anime.status] ?? anime.status"
          :tone="ANIME_STATUS_TONE[anime.status]"
        />
      </div>

      <span v-if="finished" class="badge-done" title="已看完">
        <AppIcon name="check" :size="12" />
      </span>

      <!-- 悬浮暗幕：进度与操作 -->
      <div class="poster-scrim" @click.stop>
        <div class="scrim-progress">
          <ProgressBar
            :value="progress"
            :tone="finished ? 'accent' : 'primary'"
            :height="3"
            :label="`观看进度 ${progressLabel}`"
          />
          <span class="scrim-progress-text num">{{ progressLabel }}</span>
        </div>
        <div class="scrim-actions">
          <button class="btn btn-primary btn-sm" type="button" @click="emit('play', anime)">
            <AppIcon name="play" :size="13" />
            {{ watched > 0 && !finished ? '继续观看' : '开始观看' }}
          </button>
          <button class="btn btn-sm scrim-more" type="button" @click="emit('open', anime)">
            详情
          </button>
        </div>
      </div>
    </div>

    <div class="poster-meta">
      <h3 class="poster-title clamp-2">{{ anime.title }}</h3>
      <p class="poster-sub num">
        <span>{{ progressLabel }}</span>
        <template v-if="tags.length">
          <span class="dot-sep">·</span>
          <span class="poster-tags">{{ tags.join(' / ') }}</span>
        </template>
      </p>
    </div>
  </article>
</template>

<style scoped>
.poster-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  cursor: pointer;
  outline: none;
}

.poster-shell {
  position: relative;
  border-radius: var(--radius);
  border: 1px solid var(--border);
  background: var(--bg-surface);
  overflow: hidden;
  transition: transform var(--dur) var(--ease-out), border-color var(--dur) var(--ease-out),
    box-shadow var(--dur) var(--ease-out);
}

/* 悬浮：一次位移 + 一层洋红辉光，只此两处 */
.poster-card:hover .poster-shell,
.poster-card:focus-visible .poster-shell {
  transform: translateY(-5px);
  border-color: var(--primary-line);
  box-shadow: 0 18px 36px -18px rgba(0, 0, 0, 0.9), 0 0 0 1px rgba(244, 63, 110, 0.18),
    0 14px 44px -22px var(--primary-glow);
}

.poster-art {
  transition: transform var(--dur-slow) var(--ease-out), filter var(--dur) var(--ease-out);
}

.poster-card:hover .poster-art {
  transform: scale(1.035);
}

.poster-card.finished .poster-art {
  filter: saturate(0.72) brightness(0.88);
}

.poster-badges {
  position: absolute;
  top: var(--sp-2);
  left: var(--sp-2);
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  pointer-events: none;
}

.badge-rating {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 22px;
  padding: 0 var(--sp-2);
  border-radius: var(--radius-sm);
  background: rgba(8, 9, 13, 0.78);
  backdrop-filter: blur(4px);
  color: var(--gold);
  font-size: var(--fs-xs);
  font-weight: 600;
}

.badge-status {
  backdrop-filter: blur(4px);
}

.badge-done {
  position: absolute;
  top: var(--sp-2);
  right: var(--sp-2);
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--accent);
  color: #06201d;
}

/* 暗幕默认完全退出，避免静态海报墙上出现半透明块 */
.poster-scrim {
  position: absolute;
  inset: auto 0 0 0;
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-5) var(--sp-3) var(--sp-3);
  background: linear-gradient(180deg, transparent, rgba(6, 8, 12, 0.86) 42%, rgba(6, 8, 12, 0.96));
  opacity: 0;
  transform: translateY(8px);
  transition: opacity var(--dur) var(--ease-out), transform var(--dur) var(--ease-out);
  cursor: default;
}

.poster-card:hover .poster-scrim,
.poster-card:focus-within .poster-scrim {
  opacity: 1;
  transform: translateY(0);
}

.scrim-progress {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
}

.scrim-progress-text {
  font-size: var(--fs-xs);
  color: var(--text-secondary);
  white-space: nowrap;
}

.scrim-actions {
  display: flex;
  gap: var(--sp-2);
}

.scrim-actions .btn {
  flex: 1;
}

.scrim-more {
  flex: 0 0 auto !important;
  background: rgba(255, 255, 255, 0.08);
  border-color: rgba(255, 255, 255, 0.14);
}

.poster-meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 0 2px;
}

.poster-title {
  font-size: var(--fs-base);
  font-weight: 500;
  line-height: var(--lh-tight);
  color: var(--text-primary);
  transition: color var(--dur-fast) var(--ease-out);
}

.poster-card:hover .poster-title {
  color: #fff;
}

.poster-sub {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: var(--fs-xs);
  color: var(--text-muted);
  min-width: 0;
}

.poster-tags {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dot-sep {
  color: var(--border-strong);
}
</style>
