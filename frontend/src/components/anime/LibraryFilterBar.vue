<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import { ANIME_STATUS_TEXT } from '@/utils/format'
import type { AnimeStats, AnimeStatus } from '@/api/types'

/** 筛选条：搜索 + 状态分档 + 排序。状态分档带上数量，让筛选器本身也提供信息。 */
const props = defineProps<{
  keyword: string
  status: AnimeStatus | ''
  sort: string
  stats: AnimeStats | null
  total: number
}>()

const emit = defineEmits<{
  (e: 'update:keyword', value: string): void
  (e: 'update:status', value: AnimeStatus | ''): void
  (e: 'update:sort', value: string): void
}>()

const STATUS_ORDER: AnimeStatus[] = ['WATCHING', 'PLANNED', 'COMPLETED', 'PAUSED', 'DROPPED']

function countOf(status: AnimeStatus | ''): number | null {
  if (!props.stats) return null
  if (status === '') return props.stats.total
  const key = status.toLowerCase() as keyof AnimeStats
  const value = props.stats[key]
  return typeof value === 'number' ? value : null
}

const SORTS = [
  { value: 'created', label: '最近添加' },
  { value: 'rating', label: '评分最高' },
  { value: 'progress', label: '观看进度' },
  { value: 'title', label: '名称' },
]
</script>

<template>
  <div class="filter-bar">
    <div class="search">
      <span class="search-icon"><AppIcon name="search" :size="15" /></span>
      <input
        class="input"
        type="search"
        placeholder="搜索番剧名称…"
        :value="props.keyword"
        @input="emit('update:keyword', ($event.target as HTMLInputElement).value)"
      />
    </div>

    <div class="chips">
      <button
        class="chip"
        :class="{ active: props.status === '' }"
        type="button"
        @click="emit('update:status', '')"
      >
        全部
        <span v-if="countOf('') !== null" class="chip-count num">{{ countOf('') }}</span>
      </button>
      <button
        v-for="item in STATUS_ORDER"
        :key="item"
        class="chip"
        :class="{ active: props.status === item }"
        type="button"
        @click="emit('update:status', item)"
      >
        {{ ANIME_STATUS_TEXT[item] }}
        <span v-if="countOf(item) !== null" class="chip-count num">{{ countOf(item) }}</span>
      </button>
    </div>

    <div class="sort">
      <label class="sort-label" for="library-sort">排序</label>
      <select
        id="library-sort"
        class="select"
        :value="props.sort"
        @change="emit('update:sort', ($event.target as HTMLSelectElement).value)"
      >
        <option v-for="item in SORTS" :key="item.value" :value="item.value">{{ item.label }}</option>
      </select>
    </div>
  </div>
</template>

<style scoped>
.filter-bar {
  display: flex;
  align-items: center;
  gap: var(--sp-4);
  flex-wrap: wrap;
  padding: var(--sp-4) 0 var(--sp-5);
}

.chips {
  display: flex;
  align-items: center;
  gap: var(--sp-1);
  flex-wrap: wrap;
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 var(--sp-3);
  border-radius: var(--radius-sm);
  border: 1px solid transparent;
  color: var(--text-secondary);
  font-size: var(--fs-base);
  transition: background var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out);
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

.sort {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  margin-left: auto;
}

.sort-label {
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.sort .select {
  width: 128px;
}

@media (max-width: 720px) {
  .sort {
    margin-left: 0;
  }
}
</style>
