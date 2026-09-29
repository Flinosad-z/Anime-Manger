<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import PosterFrame from '@/components/ui/PosterFrame.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import { formatEpisode, formatWeekday } from '@/utils/format'
import { posterStyle } from '@/utils/poster'
import type { Anime } from '@/api/types'

/**
 * 「正在放映」头版：首页的第一屏。
 * 用当前在看的番剧做沉浸式背景，把「接着看」这个动作放在最显眼的位置。
 */
const props = defineProps<{ anime: Anime }>()

const emit = defineEmits<{
  (e: 'open', anime: Anime): void
  (e: 'play', anime: Anime): void
}>()

const total = computed(() => props.anime.episodeCount || props.anime.totalEpisodes || 0)
const watched = computed(() => props.anime.watchedCount ?? 0)
const nextEpisode = computed(() => Math.min(total.value || watched.value + 1, watched.value + 1))
const progress = computed(() => (total.value ? watched.value / total.value : 0))
const backdrop = computed(() => posterStyle(props.anime.title))

const meta = computed(() =>
  [
    props.anime.rating ? `评分 ${props.anime.rating.toFixed(1)}` : '',
    props.anime.airWeekday ? `每周${formatWeekday(props.anime.airWeekday).replace('周', '')}更新` : '',
    total.value ? `共 ${total.value} 集` : '',
  ].filter(Boolean),
)
</script>

<template>
  <section class="screening" @click="emit('open', anime)">
    <!-- 背景：封面放大虚化，只保留氛围，不承担信息 -->
    <div class="screening-backdrop" :style="backdrop">
      <img
        v-if="anime.coverUrl"
        class="screening-backdrop-img"
        :src="anime.coverUrl"
        alt=""
        aria-hidden="true"
      />
      <div class="screening-scrim" />
    </div>

    <div class="screening-body">
      <div class="screening-cover">
        <PosterFrame :src="anime.coverUrl" :title="anime.title" ratio="2 / 3" />
      </div>

      <div class="screening-info">
        <span class="screening-flag">
          <span class="rec-dot" />
          正在放映
        </span>

        <h1 class="screening-title">{{ anime.title }}</h1>
        <p v-if="anime.originalTitle" class="screening-original">{{ anime.originalTitle }}</p>

        <p v-if="meta.length" class="screening-meta num">
          <span v-for="(item, i) in meta" :key="item">
            <span v-if="i > 0" class="meta-sep">/</span>{{ item }}
          </span>
        </p>

        <p v-if="anime.summary" class="screening-summary clamp-2">{{ anime.summary }}</p>

        <div class="screening-actions" @click.stop>
          <button class="btn btn-primary btn-lg" type="button" @click="emit('play', anime)">
            <AppIcon name="play" :size="16" />
            继续观看 第 {{ formatEpisode(nextEpisode) }} 话
          </button>
          <button class="btn btn-lg" type="button" @click="emit('open', anime)">
            <AppIcon name="info" :size="16" />
            详情
          </button>
        </div>

        <div class="screening-progress">
          <ProgressBar
            :value="progress"
            :height="3"
            :label="`《${anime.title}》观看进度`"
          />
          <span class="screening-progress-text num">
            已看 {{ watched }} / {{ total || '?' }} 集
          </span>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.screening {
  position: relative;
  margin-bottom: var(--sp-6);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  overflow: hidden;
  cursor: pointer;
  background: var(--bg-surface);
  transition: border-color var(--dur) var(--ease-out);
}

.screening:hover {
  border-color: var(--border-hover);
}

.screening-backdrop {
  position: absolute;
  inset: 0;
}

/* 虚化背景不是装饰：它把海报墙的「平面」变成第一屏的「空间」 */
.screening-backdrop-img {
  position: absolute;
  inset: -12%;
  width: 124%;
  height: 124%;
  object-fit: cover;
  filter: blur(46px) saturate(1.35) brightness(0.62);
  opacity: 0.85;
}

.screening-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(90deg, rgba(11, 13, 18, 0.94) 6%, rgba(11, 13, 18, 0.72) 48%, rgba(11, 13, 18, 0.9) 100%),
    linear-gradient(180deg, rgba(11, 13, 18, 0.5), rgba(11, 13, 18, 0.95));
}

.screening-body {
  position: relative;
  display: flex;
  gap: var(--sp-5);
  padding: var(--sp-6);
  align-items: flex-start;
}

.screening-cover {
  flex: none;
  width: 148px;
  border-radius: var(--radius);
  border: 1px solid rgba(255, 255, 255, 0.1);
  box-shadow: 0 20px 44px -18px rgba(0, 0, 0, 0.95), 0 0 42px -20px var(--primary-glow);
  overflow: hidden;
}

.screening-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding-top: var(--sp-1);
}

.screening-flag {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.rec-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--primary);
  box-shadow: 0 0 10px 1px var(--primary-glow);
  animation: rec 2.4s var(--ease-out) infinite;
}

@keyframes rec {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.35;
  }
}

@media (prefers-reduced-motion: reduce) {
  .rec-dot {
    animation: none;
  }
}

.screening-title {
  font-family: var(--font-display);
  font-size: var(--fs-4xl);
  font-weight: 600;
  letter-spacing: -0.025em;
  line-height: 1.08;
  color: #fff;
}

.screening-original {
  font-size: var(--fs-md);
  color: var(--text-secondary);
}

.screening-meta {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  margin-top: var(--sp-1);
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.meta-sep {
  margin-right: var(--sp-2);
  color: var(--border-strong);
}

.screening-summary {
  max-width: 58ch;
  font-size: var(--fs-base);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
}

.screening-actions {
  display: flex;
  gap: var(--sp-3);
  margin-top: var(--sp-3);
}

.screening-progress {
  display: flex;
  align-items: center;
  gap: var(--sp-4);
  margin-top: var(--sp-4);
  max-width: 520px;
}

.screening-progress-text {
  font-size: var(--fs-xs);
  color: var(--text-secondary);
  white-space: nowrap;
}

@media (max-width: 860px) {
  .screening-body {
    flex-direction: column;
    padding: var(--sp-5);
  }

  .screening-cover {
    width: 120px;
  }

  .screening-title {
    font-size: var(--fs-2xl);
  }
}
</style>
