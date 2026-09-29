<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import ResourceFilterBar from '@/components/discover/ResourceFilterBar.vue'
import ResourceResults from '@/components/discover/ResourceResults.vue'
import AiFilterPanel from '@/components/discover/AiFilterPanel.vue'
import DownloadSubmitModal from '@/components/discover/DownloadSubmitModal.vue'
import { describeError, resourceApi } from '@/api'
import type { AiFilterResult, Resource, ResourceSort } from '@/api/types'
import { useUiStore } from '@/stores/ui'

const route = useRoute()
const router = useRouter()
const ui = useUiStore()

const keyword = ref(String(route.query.keyword ?? ''))
const resolution = ref('')
const language = ref('')
const subgroup = ref('')
const sort = ref<ResourceSort | ''>('date')

const results = ref<Resource[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const loading = ref(false)
const errorText = ref('')
const searched = ref(false)

const subgroups = ref<string[]>([])
const aiOpen = ref(false)
const submitTarget = ref<Resource | null>(null)

const activeFilterCount = computed(
  () => [resolution.value, language.value, subgroup.value].filter(Boolean).length,
)
const hasMore = computed(() => results.value.length < total.value)

/**
 * 一条都没筛到时，如果原因出在字幕组上，就把这个关键词下真实存在的字幕组列出来。
 *
 * 死路要变成下一步动作：用户看到 0 条时最需要知道的是「我报的这个名字，这个关键词下
 * 到底有没有人这么写」。不列的话，他只能自己一个个去试下拉选项。
 */
const subgroupHint = computed(() => {
  if (!searched.value || loading.value || total.value > 0 || !subgroup.value) return ''
  const others = subgroups.value.filter((name) => name !== subgroup.value)
  if (!others.length) return ''
  const shown = others.slice(0, 6).join(' / ')
  const rest = others.length > 6 ? ` 等共 ${others.length} 个` : ''
  return `按字幕组「${subgroup.value}」没筛到。这个关键词下实际存在的字幕组有：${shown}${rest}。`
})

async function runSearch(targetPage = 1) {
  const kw = keyword.value.trim()
  if (!kw) {
    errorText.value = '请输入关键词，例如「葬送的芙莉莲」或「孤独摇滚」'
    return
  }
  loading.value = true
  errorText.value = ''
  page.value = targetPage
  try {
    const data = await resourceApi.search({
      keyword: kw,
      resolution: resolution.value,
      language: language.value,
      subgroup: subgroup.value,
      sort: sort.value || undefined,
      page: targetPage,
      size: pageSize,
    })
    results.value = targetPage === 1 ? data.list : [...results.value, ...data.list]
    total.value = data.total
    searched.value = true
    if (targetPage === 1) {
      void router.replace({ query: { keyword: kw } })
      // 字幕组候选要跟着关键词走。以前只在页面加载时拉过一次，所以用搜索框现场搜索时
      // 下拉永远是空的，AI 也就拿不到候选——它回「因无候选字幕组，无法匹配」正是这么来的
      void loadSubgroups()
    }
  } catch (error) {
    errorText.value = describeError(error)
    if (targetPage === 1) {
      results.value = []
      total.value = 0
    }
  } finally {
    loading.value = false
  }
}

async function loadSubgroups() {
  const kw = keyword.value.trim()
  if (!kw) return
  try {
    const list = await resourceApi.subgroups(kw)
    subgroups.value = withActiveSubgroup(list.map((item) => item.subgroup))
  } catch {
    // 候选拉不到（mikan 抖动、字幕组统计失败、演示模式兜底）时，至少把当前生效的
    // 字幕组留在下拉里——否则下拉显示「全部字幕组」而请求实际带着条件，页面在说谎
    subgroups.value = subgroup.value ? [subgroup.value] : []
  }
}

/**
 * 当前生效的字幕组一定要出现在选项里。
 *
 * AI 给的名字可能不在候选列表里（用户说的是简称，或这个关键词下没人这么写），
 * 这时下拉框选不中任何一项，浏览器会退回显示第一项「全部字幕组」——
 * 看起来没筛，实际筛了，而且筛出 0 条，用户完全找不到原因。
 */
function withActiveSubgroup(names: string[]): string[] {
  if (!subgroup.value || names.includes(subgroup.value)) return names
  return [...names, subgroup.value]
}

function setResolution(value: string) {
  resolution.value = value
  void runSearch(1)
}

function setLanguage(value: string) {
  language.value = value
  void runSearch(1)
}

function setSubgroup(value: string) {
  subgroup.value = value
  void runSearch(1)
}

function setSort(value: ResourceSort | '') {
  sort.value = value
  void runSearch(1)
}

function applyAiFilters(filters: AiFilterResult) {
  if (filters.resolution) resolution.value = filters.resolution
  if (filters.language) language.value = filters.language
  if (filters.subgroup) {
    subgroup.value = filters.subgroup
    // 先补进选项再重搜。loadSubgroups 也会保证这一点，但它是异步的，
    // 中间那一小段下拉会显示「全部字幕组」，而请求已经带着条件了
    subgroups.value = withActiveSubgroup(subgroups.value)
  }
  if (filters.sort) sort.value = filters.sort
  ui.toast.info('已应用 AI 筛选条件', '正在按新条件重新搜索')
  void runSearch(1)
}

function resetFilters() {
  resolution.value = ''
  language.value = ''
  subgroup.value = ''
  sort.value = 'date'
  void runSearch(1)
}

function onSubmitted() {
  void runSearch(1)
}

onMounted(() => {
  if (keyword.value) {
    void runSearch(1)
    void loadSubgroups()
  }
})
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1 class="page-title">发现资源</h1>
        <p class="page-sub">
          从 mikan 搜索资源，挑一条交给 qBittorrent
          <template v-if="searched">
            <span class="dot-sep">·</span>
            命中 <span class="num">{{ total }}</span> 条
          </template>
        </p>
      </div>
      <button
        class="btn"
        :class="{ 'btn-accent': aiOpen }"
        type="button"
        @click="aiOpen = !aiOpen"
      >
        <AppIcon name="sparkle" :size="15" />
        {{ aiOpen ? '收起 AI 筛选' : 'AI 筛选' }}
      </button>
    </header>

    <form class="search-row" @submit.prevent="runSearch(1)">
      <div class="search">
        <span class="search-icon"><AppIcon name="search" :size="16" /></span>
        <input
          v-model="keyword"
          class="input"
          type="search"
          placeholder="番剧名、日文名或关键词，回车开始搜索"
        />
      </div>
      <button class="btn btn-primary btn-lg" type="submit" :disabled="loading">
        <AppIcon name="search" :size="16" />
        {{ loading ? '搜索中…' : '搜索' }}
      </button>
    </form>

    <ResourceFilterBar
      v-if="searched"
      :resolution="resolution"
      :language="language"
      :subgroup="subgroup"
      :sort="sort"
      :subgroups="subgroups"
      :active-count="activeFilterCount"
      class="filters"
      @update:resolution="setResolution"
      @update:language="setLanguage"
      @update:subgroup="setSubgroup"
      @update:sort="setSort"
      @reset="resetFilters"
    />

    <div class="content-row" :class="{ 'with-panel': aiOpen }">
      <ResourceResults
        :results="results"
        :loading="loading"
        :error-text="errorText"
        :searched="searched"
        :keyword="keyword.trim()"
        :active-filter-count="activeFilterCount"
        :has-more="hasMore"
        :total="total"
        :subgroup-hint="subgroupHint"
        @retry="runSearch(1)"
        @reset="resetFilters"
        @download="(resource) => (submitTarget = resource)"
        @load-more="runSearch(page + 1)"
      />

      <AiFilterPanel
        v-if="aiOpen"
        :keyword="keyword"
        :subgroups="subgroups"
        @apply="applyAiFilters"
        @close="aiOpen = false"
      />
    </div>

    <DownloadSubmitModal
      :open="Boolean(submitTarget)"
      :resource="submitTarget"
      @close="submitTarget = null"
      @submitted="onSubmitted"
    />
  </div>
</template>

<style scoped>
.search-row {
  display: flex;
  gap: var(--sp-3);
  margin-bottom: var(--sp-4);
}

.filters {
  margin-bottom: var(--sp-5);
}

.content-row {
  display: flex;
  gap: var(--sp-5);
  align-items: flex-start;
}

.dot-sep {
  margin: 0 6px;
  color: var(--border-strong);
}

@media (max-width: 1100px) {
  .content-row {
    flex-direction: column;
  }
}
</style>
