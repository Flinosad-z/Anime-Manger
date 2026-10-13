<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import EpisodeGrid from '@/components/anime/EpisodeGrid.vue'
import AnimeDetailHeader from '@/components/anime/AnimeDetailHeader.vue'
import AnimeFormModal from '@/components/anime/AnimeFormModal.vue'
import { useLibraryStore } from '@/stores/library'
import { usePlayback } from '@/composables/usePlayback'
import { useUiStore } from '@/stores/ui'
import { describeError } from '@/api'
import type { Anime, AnimeStatus, Episode, PlaybackMode } from '@/api/types'
import { playbackModeOf } from '@/utils/playback'

const props = defineProps<{ id: string }>()

const router = useRouter()
const library = useLibraryStore()
const ui = useUiStore()
const playback = usePlayback()

const formOpen = ref(false)

const anime = computed<Anime | null>(() => library.detail)
const animeId = computed(() => Number(props.id))

const episodes = computed(() => library.episodes)

async function load() {
  const id = animeId.value
  if (!Number.isFinite(id)) return
  await library.fetchDetail(id)
}

onMounted(load)
watch(animeId, load)

async function onStatus(status: AnimeStatus) {
  try {
    await library.updateStatus(animeId.value, status)
    ui.toast.success('已更新观看状态', status === 'COMPLETED' ? '这部番标记为已看完' : undefined)
  } catch (error) {
    ui.toast.error('状态更新失败', describeError(error))
    void load()
  }
}

async function onToggleWatched(episode: Episode) {
  try {
    await library.setEpisodeWatched(episode.id, !episode.watched)
  } catch (error) {
    ui.toast.error('标记失败', describeError(error))
  }
}

async function onRemove() {
  if (!anime.value) return
  const ok = await ui.confirm({
    title: `从番剧库移除《${anime.value.title}》？`,
    message: '只会删除番剧库中的记录与观看进度，本地视频文件不会被删除。',
    confirmText: '移除',
    danger: true,
  })
  if (!ok) return
  try {
    await library.remove(animeId.value)
    ui.toast.success('已从番剧库移除', anime.value.title)
    void router.push({ name: 'library' })
  } catch (error) {
    ui.toast.error('移除失败', describeError(error))
  }
}

async function onPlay(episode: Episode, mode: PlaybackMode = playbackModeOf(episode)) {
  await playback.playWith(episode, mode, anime.value?.title)
  // 播放成功后刷新进度，让格子立刻反映最新状态
  void library.fetchDetail(animeId.value)
}

function onSaved() {
  void load()
}
</script>

<template>
  <div class="page detail-page">
    <!-- 加载骨架 -->
    <div v-if="library.detailLoading && !anime" class="detail-skeleton">
      <div class="skeleton detail-skeleton-backdrop" />
      <div class="detail-skeleton-body">
        <div class="skeleton detail-skeleton-cover" />
        <div class="detail-skeleton-info">
          <SkeletonBlock height="18px" width="120px" />
          <SkeletonBlock height="38px" width="62%" />
          <SkeletonBlock height="15px" width="220px" />
          <SkeletonBlock :lines="3" height="13px" />
        </div>
      </div>
    </div>

    <!-- 读取失败 -->
    <EmptyState
      v-else-if="library.detailError || !anime"
      title="没能读到这部番剧"
      :description="library.detailError || '它可能已经被移除了。'"
    >
      <button class="btn btn-primary" type="button" @click="load">
        <AppIcon name="refresh" :size="15" />
        重新加载
      </button>
      <button class="btn" type="button" @click="router.push({ name: 'library' })">返回番剧库</button>
    </EmptyState>

    <template v-else>
      <AnimeDetailHeader
        :anime="anime"
        :episodes="episodes"
        @play="onPlay"
        @status="onStatus"
        @edit="formOpen = true"
        @remove="onRemove"
      />

      <div class="detail-body">
        <EpisodeGrid :episodes="episodes" :loading="library.detailLoading" @play="onPlay" @toggle-watched="onToggleWatched" />

        <section v-if="anime.summary" class="detail-notes">
          <div class="section-title">作品信息</div>
          <dl class="notes-grid">
            <div class="note">
              <dt>放送开始</dt>
              <dd class="num">{{ anime.airDate || '—' }}</dd>
            </div>
            <div class="note">
              <dt>总集数</dt>
              <dd class="num">{{ anime.totalEpisodes || '—' }}</dd>
            </div>
            <div class="note">
              <dt>mikan 番组 ID</dt>
              <dd class="num">{{ anime.mikanBangumiId ?? '—' }}</dd>
            </div>
            <div class="note">
              <dt>Bangumi 条目</dt>
              <dd class="num">
                <a
                  v-if="anime.bangumiId"
                  class="note-link"
                  :href="`https://bgm.tv/subject/${anime.bangumiId}`"
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  {{ anime.bangumiId }}
                  <AppIcon name="external" :size="12" />
                </a>
                <span v-else>—</span>
              </dd>
            </div>
          </dl>
        </section>
      </div>

      <AnimeFormModal :open="formOpen" :anime="anime" @close="formOpen = false" @saved="onSaved" />
    </template>
  </div>
</template>

<style scoped>
/* 头版要顶到页面边缘，所以详情页自己吃掉 page 的内边距 */
.detail-page {
  padding-bottom: var(--sp-8);
}

.detail-body {
  padding: 0 var(--sp-6);
}

.detail-skeleton {
  position: relative;
}

.detail-skeleton-backdrop {
  height: 260px;
  border-radius: 0;
}

.detail-skeleton-body {
  display: flex;
  gap: var(--sp-6);
  padding: var(--sp-6);
  margin-top: calc(var(--sp-7) * -1);
  position: relative;
}

.detail-skeleton-cover {
  flex: none;
  width: 210px;
  aspect-ratio: 2 / 3;
  border-radius: var(--radius);
}

.detail-skeleton-info {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
  padding-top: var(--sp-7);
}

.detail-notes {
  margin-top: var(--sp-7);
}

.notes-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: var(--sp-4);
  padding: var(--sp-4) var(--sp-5);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.note {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.note dt {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.note dd {
  font-size: var(--fs-md);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
}

.note-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--primary);
}

.note-link:hover {
  text-decoration: underline;
}

@media (max-width: 860px) {
  .detail-body {
    padding: 0 var(--sp-5);
  }

  .detail-skeleton-cover {
    width: 148px;
  }
}
</style>
