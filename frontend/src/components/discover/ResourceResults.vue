<script setup lang="ts">
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import ResourceRow from './ResourceRow.vue'
import type { Resource } from '@/api/types'

/**
 * 搜索结果栏：把「搜索中 / 出错 / 还没搜 / 没结果 / 有结果」五种状态收在一处。
 * 这五种状态互斥又必须都好看，散在页面里会很难维护。
 */
const props = defineProps<{
  results: Resource[]
  loading: boolean
  errorText: string
  searched: boolean
  keyword: string
  activeFilterCount: number
  hasMore: boolean
  total: number
  /** 一条都没筛到且原因出在字幕组上时，由页面算好的说明；为空则用通用文案 */
  subgroupHint: string
}>()

const emit = defineEmits<{
  (e: 'retry'): void
  (e: 'reset'): void
  (e: 'download', resource: Resource): void
  (e: 'load-more'): void
}>()

// 空结果的文案由页面决定：字幕组对不上时，泛泛地说「试试放宽分辨率或语言」是错的，
// 用户该做的是换一个真正存在的字幕组名
const emptyDescription = computed(() => {
  const base = `「${props.keyword}」在当前筛选条件下没有结果`
  return props.subgroupHint
    ? `${base}。${props.subgroupHint}`
    : `${base}，试试放宽分辨率或语言，或者换个关键词。`
})
</script>

<template>
  <div class="results">
    <div v-if="props.loading && !props.results.length" class="skeleton-rows">
      <div v-for="i in 5" :key="i" class="skeleton-row">
        <SkeletonBlock height="15px" width="62%" />
        <SkeletonBlock height="20px" width="240px" />
      </div>
    </div>

    <EmptyState
      v-else-if="props.errorText && !props.results.length"
      title="没能拿到搜索结果"
      :description="props.errorText"
    >
      <button class="btn btn-primary" type="button" @click="emit('retry')">
        <AppIcon name="refresh" :size="15" />
        重试
      </button>
      <RouterLink class="btn" to="/">返回番剧库</RouterLink>
    </EmptyState>

    <EmptyState
      v-else-if="!props.searched && !props.errorText"
      title="还没有搜索"
      description="输入番剧名，比如「葬送的芙莉莲」。搜到结果后可以按分辨率、语言、字幕组筛选，也可以让 AI 用一句话帮你筛。"
    />

    <EmptyState
      v-else-if="!props.results.length"
      title="没有匹配的资源"
      :description="emptyDescription"
    >
      <button v-if="props.activeFilterCount" class="btn" type="button" @click="emit('reset')">
        清空筛选条件
      </button>
    </EmptyState>

    <div v-else class="result-list">
      <ResourceRow
        v-for="(item, index) in props.results"
        :key="item.infoHash"
        :resource="item"
        :index="index"
        @download="(resource) => emit('download', resource)"
      />
    </div>

    <div v-if="props.results.length" class="list-foot">
      <button
        v-if="props.hasMore"
        class="btn"
        type="button"
        :disabled="props.loading"
        @click="emit('load-more')"
      >
        {{ props.loading ? '加载中…' : `加载更多（还有 ${props.total - props.results.length} 条）` }}
      </button>
      <p v-else class="muted-foot">— 共 {{ props.results.length }} 条结果 —</p>
    </div>
  </div>
</template>

<style scoped>
.results {
  flex: 1;
  min-width: 0;
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  overflow: hidden;
}

.skeleton-rows {
  display: flex;
  flex-direction: column;
}

.skeleton-row {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-4);
  border-bottom: 1px solid var(--border);
}

.list-foot {
  display: flex;
  justify-content: center;
  padding: var(--sp-6) 0;
}

.muted-foot {
  font-size: var(--fs-sm);
  color: var(--text-muted);
}
</style>
