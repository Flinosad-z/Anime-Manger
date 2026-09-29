<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import EpisodeCell from './EpisodeCell.vue'
import type { Episode } from '@/api/types'

/** 选集网格：默认显示全部，可切到「未看 / 已下载」 */
const props = defineProps<{ episodes: Episode[]; loading?: boolean }>()
const emit = defineEmits<{
  (e: 'play', episode: Episode): void
  (e: 'toggle-watched', episode: Episode): void
}>()

type FilterKey = 'all' | 'unwatched' | 'ready' | 'missing'

const filter = ref<FilterKey>('all')

const FILTERS: Array<{ key: FilterKey; label: string }> = [
  { key: 'all', label: '全部' },
  { key: 'unwatched', label: '未看' },
  { key: 'ready', label: '已下载' },
  { key: 'missing', label: '未下载' },
]

const counts = computed(() => ({
  all: props.episodes.length,
  unwatched: props.episodes.filter((e) => !e.watched).length,
  ready: props.episodes.filter((e) => e.status === 'READY').length,
  missing: props.episodes.filter((e) => e.status === 'MISSING').length,
}))

const visible = computed(() => {
  switch (filter.value) {
    case 'unwatched':
      return props.episodes.filter((e) => !e.watched)
    case 'ready':
      return props.episodes.filter((e) => e.status === 'READY')
    case 'missing':
      return props.episodes.filter((e) => e.status === 'MISSING')
    default:
      return props.episodes
  }
})

const readyCount = computed(() => counts.value.ready)
const watchedCount = computed(() => props.episodes.filter((e) => e.watched).length)
</script>

<template>
  <section class="episodes">
    <div class="episodes-head">
      <div class="section-title">
        选集
        <span v-if="props.episodes.length" class="head-count num">
          已下载 {{ readyCount }} / {{ props.episodes.length }} · 已看 {{ watchedCount }}
        </span>
      </div>

      <div v-if="props.episodes.length" class="episode-filters">
        <button
          v-for="item in FILTERS"
          :key="item.key"
          class="chip"
          :class="{ active: filter === item.key }"
          type="button"
          @click="filter = item.key"
        >
          {{ item.label }}
          <span class="chip-count num">{{ counts[item.key] }}</span>
        </button>
      </div>
    </div>

    <!-- 骨架 -->
    <div v-if="props.loading" class="episode-grid">
      <div v-for="i in 12" :key="i" class="skeleton episode-skeleton" />
    </div>

    <EmptyState
      v-else-if="!props.episodes.length"
      compact
      title="还没有剧集记录"
      description="这个番剧下还没有任何剧集。去「发现资源」搜一集下载，完成后会自动登记到这里。"
    >
      <RouterLink class="btn" :to="{ name: 'discover' }">
        <AppIcon name="discover" :size="15" />
        去发现资源
      </RouterLink>
    </EmptyState>

    <EmptyState
      v-else-if="!visible.length"
      compact
      title="这个筛选下没有剧集"
      description="换一个筛选条件看看。"
    />

    <div v-else class="episode-grid">
      <EpisodeCell
        v-for="episode in visible"
        :key="episode.id"
        :episode="episode"
        @play="emit('play', $event)"
        @toggle-watched="emit('toggle-watched', $event)"
      />
    </div>
  </section>
</template>

<style scoped>
.episodes {
  margin-top: var(--sp-7);
}

.episodes-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-4);
  flex-wrap: wrap;
  margin-bottom: var(--sp-4);
}

.episodes-head :deep(.section-title) {
  margin-bottom: 0;
  flex: 1;
  min-width: 220px;
}

.head-count {
  font-family: var(--font-sans);
  font-size: var(--fs-xs);
  color: var(--text-muted);
  white-space: nowrap;
}

.episode-filters {
  display: flex;
  gap: var(--sp-1);
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 var(--sp-3);
  border-radius: var(--radius-sm);
  border: 1px solid transparent;
  color: var(--text-secondary);
  font-size: var(--fs-sm);
  transition: all var(--dur-fast) var(--ease-out);
}

.chip:hover {
  background: var(--bg-elevated);
  color: var(--text-primary);
}

.chip.active {
  background: var(--primary-soft);
  border-color: var(--primary-line);
  color: #ff8aa8;
}

.chip-count {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.chip.active .chip-count {
  color: inherit;
  opacity: 0.75;
}

.episode-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(116px, 1fr));
  gap: var(--sp-3);
}

.episode-skeleton {
  min-height: 76px;
  border-radius: var(--radius);
}
</style>
