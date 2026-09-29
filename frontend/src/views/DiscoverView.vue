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
    if (targetPage === 1) void router.replace({ query: { keyword: kw } })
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
    subgroups.value = list.map((item) => item.subgroup)
  } catch {
    subgroups.value = []
  }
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
  if (filters.subgroup) subgroup.value = filters.subgroup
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
