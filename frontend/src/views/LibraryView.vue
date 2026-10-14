<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import PosterCard from '@/components/anime/PosterCard.vue'
import PosterSkeleton from '@/components/ui/PosterSkeleton.vue'
import StatTile from '@/components/ui/StatTile.vue'
import NowScreening from '@/components/anime/NowScreening.vue'
import LibraryFilterBar from '@/components/anime/LibraryFilterBar.vue'
import AnimeFormModal from '@/components/anime/AnimeFormModal.vue'
import DefaultPlaybackPicker from '@/components/anime/DefaultPlaybackPicker.vue'
import { useLibraryStore } from '@/stores/library'
import { usePlayback } from '@/composables/usePlayback'
import type { Anime, AnimeStatus } from '@/api/types'

const router = useRouter()
const library = useLibraryStore()
const playback = usePlayback()

const keyword = ref('')
const status = ref<AnimeStatus | ''>('')
const sort = ref('created')
const formOpen = ref(false)
const editing = ref<Anime | null>(null)

/* ---------------- 排序（后端未定义排序参数，这里在已加载的数据上排序） ---------------- */
const sortedAnimes = computed(() => {
  const list = [...library.animes]
  switch (sort.value) {
    case 'rating':
      return list.sort((a, b) => (b.rating ?? 0) - (a.rating ?? 0))
    case 'progress':
      return list.sort((a, b) => library.progressOf(b) - library.progressOf(a))
    case 'title':
      return list.sort((a, b) => a.title.localeCompare(b.title, 'zh-Hans-CN'))
    default:
      return list
  }
})

const isFiltering = computed(() => Boolean(keyword.value.trim()) || status.value !== '')
const showHero = computed(() => !isFiltering.value && library.nowScreening)
const hasData = computed(() => library.animes.length > 0)
const showSkeleton = computed(() => library.listLoading && !hasData.value)

/* ---------------- 搜索防抖 ---------------- */
let timer: number | null = null
watch(keyword, (value) => {
  if (timer !== null) window.clearTimeout(timer)
  timer = window.setTimeout(() => {
    void library.fetchList({ keyword: value, page: 1 })
  }, 320)
})

watch(status, (value) => {
  void library.fetchList({ status: value, page: 1 })
})

function openDetail(anime: Anime) {
  void router.push({ name: 'anime-detail', params: { id: anime.id } })
}

function openCreate() {
  editing.value = null
  formOpen.value = true
}

function onSaved() {
  void library.fetchList({ page: 1 })
  void library.fetchStats()
}

function retry() {
  void library.fetchList({ page: 1 })
  void library.fetchStats()
}

onMounted(() => {
  void library.fetchStats()
  if (!hasData.value) {
    void library.fetchList({ page: 1 })
  }
})
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1 class="page-title">番剧库</h1>
        <p class="page-sub">
          共 <span class="num">{{ library.total || library.animes.length }}</span> 部收藏
          <template v-if="library.stats">
            <span class="dot-sep">·</span>
            已看 <span class="num">{{ library.stats.watchedEpisodes }}</span> 集
          </template>
        </p>
      </div>
      <div class="row">
        <DefaultPlaybackPicker />
        <button class="btn" type="button" @click="router.push({ name: 'discover' })">
          <AppIcon name="discover" :size="15" />
          找资源
        </button>
        <button class="btn btn-primary" type="button" @click="openCreate">
          <AppIcon name="plus" :size="15" />
          添加番剧
        </button>
      </div>
    </header>

    <!-- 统计条：一条分隔线上排开四个数字，不拆成四张卡片 -->
    <section class="stats-strip">
      <StatTile label="收藏总数" :value="library.stats?.total ?? 0" unit="部" :loading="!library.stats" />
      <StatTile
        label="正在追"
        :value="library.stats?.watching ?? 0"
        unit="部"
        tone="primary"
        :loading="!library.stats"
      />
      <StatTile
        label="已看完"
        :value="library.stats?.completed ?? 0"
        unit="部"
        tone="accent"
        :loading="!library.stats"
      />
      <StatTile
        label="已看集数"
        :value="library.stats?.watchedEpisodes ?? 0"
        :hint="library.stats ? `总集数 ${library.stats.totalEpisodes}` : ''"
        tone="gold"
        :loading="!library.stats"
      />
    </section>

    <NowScreening
      v-if="showHero && library.nowScreening"
      :anime="library.nowScreening"
      @open="openDetail"
      @play="playback.playAnime"
    />

    <LibraryFilterBar
      v-model:keyword="keyword"
      v-model:status="status"
      v-model:sort="sort"
      :stats="library.stats"
      :total="library.total"
    />

    <!-- 骨架屏 -->
    <PosterSkeleton v-if="showSkeleton" :count="12" />

    <!-- 读取失败 -->
    <EmptyState
      v-else-if="library.listError && !hasData"
      title="没能读到番剧库"
      :description="library.listError"
    >
      <button class="btn btn-primary" type="button" @click="retry">
        <AppIcon name="refresh" :size="15" />
        重新加载
      </button>
    </EmptyState>

    <!-- 空状态 -->
    <EmptyState
      v-else-if="!hasData && isFiltering"
      title="没有符合条件的番剧"
      description="换个关键词，或者清掉状态筛选再看看。"
    >
      <button
        class="btn"
        type="button"
        @click="
          () => {
            keyword = ''
            status = ''
          }
        "
      >
        清空筛选
      </button>
    </EmptyState>

    <EmptyState
      v-else-if="!hasData"
      title="放映室还是空的"
      description="从 mikan 搜一部番，把资源交给 qBittorrent，下载完成后就会出现在这里。"
    >
      <button class="btn btn-primary" type="button" @click="router.push({ name: 'discover' })">
        <AppIcon name="discover" :size="15" />
        去发现资源
      </button>
      <button class="btn" type="button" @click="openCreate">手动添加</button>
    </EmptyState>

    <!-- 海报墙 -->
    <template v-else>
      <div class="poster-wall">
        <PosterCard
          v-for="anime in sortedAnimes"
          :key="anime.id"
          :anime="anime"
          @open="openDetail"
          @play="playback.playAnime"
        />
      </div>

      <div class="wall-foot">
        <button
          v-if="library.hasMore"
          class="btn"
          type="button"
          :disabled="library.listLoading"
          @click="library.loadMore()"
        >
          {{ library.listLoading ? '加载中…' : `加载更多（还有 ${library.total - library.animes.length} 部）` }}
        </button>
        <p v-else class="muted-foot">
          — 已经到底了，共 {{ library.animes.length }} 部 —
        </p>
      </div>
    </template>

    <AnimeFormModal :open="formOpen" :anime="editing" @close="formOpen = false" @saved="onSaved" />
  </div>
</template>

<style scoped>
.stats-strip {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  margin-bottom: var(--sp-6);
  overflow: hidden;
}

.stats-strip > :deep(.stat) + :deep(.stat) {
  border-left: 1px solid var(--border);
}

.poster-wall {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(168px, 1fr));
  gap: var(--sp-5) var(--sp-4);
}

.wall-foot {
  display: flex;
  justify-content: center;
  padding: var(--sp-7) 0 var(--sp-4);
}

.muted-foot {
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.dot-sep {
  margin: 0 6px;
  color: var(--border-strong);
}

@media (max-width: 900px) {
  .stats-strip {
    grid-template-columns: repeat(2, 1fr);
  }

  .stats-strip > :deep(.stat):nth-child(3) {
    border-left: none;
  }

  .stats-strip > :deep(.stat):nth-child(n + 3) {
    border-top: 1px solid var(--border);
  }
}
</style>
