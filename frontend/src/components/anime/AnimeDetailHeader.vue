<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import PosterFrame from '@/components/ui/PosterFrame.vue'
import StatusPill from '@/components/ui/StatusPill.vue'
import AnimeDetailActions from './AnimeDetailActions.vue'
import type { Anime, AnimeStatus, Episode, PlaybackMode } from '@/api/types'
import { ANIME_STATUS_TEXT, formatDate, formatEpisode, formatWeekday } from '@/utils/format'
import { ANIME_STATUS_TONE } from '@/utils/status'
import { posterStyle } from '@/utils/poster'

/** 详情页头版：封面虚化铺底，把海报墙的平面变成一个有纵深的空间 */
const props = defineProps<{ anime: Anime; episodes: Episode[] }>()
const emit = defineEmits<{
  (e: 'play', episode: Episode, mode: PlaybackMode): void
  (e: 'status', status: AnimeStatus): void
  (e: 'edit'): void
  (e: 'remove'): void
}>()

const total = computed(() => props.anime.episodeCount || props.anime.totalEpisodes || 0)
const watched = computed(() => props.episodes.filter((e) => e.watched).length)
const progress = computed(() => (total.value ? watched.value / total.value : 0))
const backdrop = computed(() => posterStyle(props.anime.title))

const nextEpisode = computed<Episode | null>(() => {
  const ready = props.episodes.filter((e) => e.status === 'READY')
  if (!ready.length) return null
  const resume = ready.find(
    (e) => !e.watched && e.progressSeconds > 0 && e.progressSeconds < (e.durationSeconds ?? 0),
  )
  return resume ?? ready.find((e) => !e.watched) ?? null
})

const tags = computed(() =>
  (props.anime.tags ?? '')
    .split(/[,，]/)
    .map((t) => t.trim())
    .filter(Boolean),
)

const meta = computed(() =>
  [
    props.anime.airDate ? `${formatDate(props.anime.airDate)} 开播` : '',
    props.anime.airWeekday ? `每周${formatWeekday(props.anime.airWeekday).replace('周', '')}` : '',
    total.value ? `全 ${total.value} 集` : '',
    props.anime.originalTitle ? '' : '',
  ].filter(Boolean),
)
</script>

<template>
  <header class="detail-head">
    <div class="head-backdrop" :style="backdrop">
      <img
        v-if="props.anime.coverUrl"
        class="head-backdrop-img"
        :src="props.anime.coverUrl"
        alt=""
        aria-hidden="true"
      />
      <div class="head-scrim" />
    </div>

    <div class="head-body">
      <div class="head-cover">
        <PosterFrame :src="props.anime.coverUrl" :title="props.anime.title" ratio="2 / 3" eager />
      </div>

      <div class="head-info">
        <div class="head-flags">
          <StatusPill
            :label="ANIME_STATUS_TEXT[props.anime.status] ?? props.anime.status"
            :tone="ANIME_STATUS_TONE[props.anime.status]"
            dot
            :pulse="props.anime.status === 'WATCHING'"
          />
          <span v-if="props.anime.rating" class="head-rating num">
            <AppIcon name="star" :size="13" />
            {{ props.anime.rating.toFixed(1) }}
          </span>
          <span v-if="nextEpisode" class="head-next num">
            下一集 第 {{ formatEpisode(nextEpisode.episodeNo) }} 话
          </span>
        </div>

        <h1 class="head-title">{{ props.anime.title }}</h1>
        <p v-if="props.anime.originalTitle" class="head-original">{{ props.anime.originalTitle }}</p>

        <p v-if="meta.length" class="head-meta num">
          <span v-for="(item, i) in meta" :key="item">
            <span v-if="i > 0" class="meta-sep">/</span>{{ item }}
          </span>
        </p>

        <div v-if="tags.length" class="head-tags">
          <span v-for="tag in tags" :key="tag" class="pill">{{ tag }}</span>
        </div>

        <p v-if="props.anime.summary" class="head-summary">{{ props.anime.summary }}</p>

        <AnimeDetailActions
          :status="props.anime.status"
          :next-episode="nextEpisode"
          :watched="watched"
          :total="total"
          :progress="progress"
          @play="(episode, mode) => emit('play', episode, mode)"
          @status="(status) => emit('status', status)"
          @edit="emit('edit')"
          @remove="emit('remove')"
        />
      </div>
    </div>
  </header>
</template>

<style scoped>
.detail-head {
  position: relative;
  margin: calc(var(--sp-6) * -1) calc(var(--sp-6) * -1) 0;
  border-bottom: 1px solid var(--border);
  overflow: hidden;
}

.head-backdrop {
  position: absolute;
  inset: 0;
}

.head-backdrop-img {
  position: absolute;
  inset: -14%;
  width: 128%;
  height: 128%;
  object-fit: cover;
  filter: blur(54px) saturate(1.4) brightness(0.55);
  opacity: 0.9;
}

/* 遮罩把背景压回底色，保证正文对比度足够 */
.head-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(11, 13, 18, 0.62) 0%, rgba(11, 13, 18, 0.9) 58%, var(--bg-base) 100%),
    linear-gradient(90deg, rgba(11, 13, 18, 0.86), rgba(11, 13, 18, 0.55) 55%, rgba(11, 13, 18, 0.86));
}

.head-body {
  position: relative;
  display: flex;
  gap: var(--sp-6);
  padding: var(--sp-7) var(--sp-6) var(--sp-6);
  align-items: flex-start;
}

.head-cover {
  flex: none;
  width: 210px;
  border-radius: var(--radius);
  border: 1px solid rgba(255, 255, 255, 0.1);
  box-shadow: 0 26px 60px -24px rgba(0, 0, 0, 0.98), 0 0 56px -26px var(--primary-glow);
  overflow: hidden;
}

.head-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.head-flags {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  flex-wrap: wrap;
}

.head-rating {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--gold);
  font-size: var(--fs-md);
  font-weight: 600;
}

.head-next {
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.head-title {
  font-family: var(--font-display);
  font-size: var(--fs-4xl);
  font-weight: 600;
  letter-spacing: -0.028em;
  line-height: 1.06;
  color: #fff;
}

.head-original {
  font-size: var(--fs-lg);
  color: var(--text-secondary);
}

.head-meta {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  font-size: var(--fs-base);
  color: var(--text-muted);
}

.meta-sep {
  margin-right: var(--sp-2);
  color: var(--border-strong);
}

.head-tags {
  display: flex;
  gap: var(--sp-2);
  flex-wrap: wrap;
}

.head-summary {
  max-width: 68ch;
  font-size: var(--fs-md);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
}

@media (max-width: 860px) {
  .head-body {
    flex-direction: column;
    padding: var(--sp-6) var(--sp-5) var(--sp-5);
  }

  .head-cover {
    width: 148px;
  }

  .head-title {
    font-size: var(--fs-2xl);
  }
}
</style>
