import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { animeApi, describeError } from '@/api'
import type { Anime, AnimeDetail, AnimeQuery, AnimeStats, AnimeStatus, Episode } from '@/api/types'

export const useLibraryStore = defineStore('library', () => {
  const animes = ref<Anime[]>([])
  const stats = ref<AnimeStats | null>(null)
  const total = ref(0)

  const listLoading = ref(false)
  const listError = ref('')
  const statsError = ref('')

  const query = ref<AnimeQuery>({ keyword: '', status: '', page: 1, size: 24 })

  const detail = ref<AnimeDetail | null>(null)
  const episodes = ref<Episode[]>([])
  const detailLoading = ref(false)
  const detailError = ref('')

  /* ---------------- 派生 ---------------- */
  const progressOf = (anime: Anime) => {
    const watched = anime.watchedCount ?? 0
    const totalEp = anime.episodeCount || anime.totalEpisodes || 0
    if (!totalEp) return 0
    return Math.min(1, watched / totalEp)
  }

  /** 首页「正在放映」：在看且进度介于 0 和 1 之间，取集数最多的那部 */
  const nowScreening = computed<Anime | null>(() => {
    const watching = animes.value.filter((a) => a.status === 'WATCHING')
    if (!watching.length) return null
    return [...watching].sort((a, b) => progressOf(b) - progressOf(a))[0] ?? null
  })

  const hasMore = computed(() => animes.value.length < total.value)

  /* ---------------- 动作 ---------------- */
  async function fetchStats() {
    try {
      stats.value = await animeApi.stats()
      statsError.value = ''
    } catch (error) {
      statsError.value = describeError(error)
    }
  }

  async function fetchList(patch: Partial<AnimeQuery> = {}, append = false) {
    query.value = { ...query.value, ...patch }
    listLoading.value = true
    listError.value = ''
    try {
      const page = await animeApi.list(query.value)
      animes.value = append ? [...animes.value, ...page.list] : page.list
      total.value = page.total
    } catch (error) {
      listError.value = describeError(error)
      if (!append) {
        animes.value = []
        total.value = 0
      }
    } finally {
      listLoading.value = false
    }
  }

  function loadMore() {
    if (listLoading.value || !hasMore.value) return
    return fetchList({ page: (query.value.page ?? 1) + 1 }, true)
  }

  async function fetchDetail(id: number) {
    detailLoading.value = true
    detailError.value = ''
    try {
      const data = await animeApi.detail(id)
      detail.value = data
      episodes.value = data.episodes ?? []
      if (!data.episodes) {
        await fetchEpisodes(id)
      }
    } catch (error) {
      detail.value = null
      episodes.value = []
      detailError.value = describeError(error)
    } finally {
      detailLoading.value = false
    }
  }

  async function fetchEpisodes(animeId: number) {
    try {
      episodes.value = await animeApi.episodes(animeId)
    } catch {
      episodes.value = []
    }
  }

  async function updateStatus(id: number, status: AnimeStatus) {
    const updated = await animeApi.updateStatus(id, status)
    const index = animes.value.findIndex((a) => a.id === id)
    if (index >= 0) animes.value[index] = { ...animes.value[index], ...updated }
    if (detail.value?.id === id) detail.value = { ...detail.value, status }
    return updated
  }

  async function remove(id: number) {
    await animeApi.remove(id)
    animes.value = animes.value.filter((a) => a.id !== id)
    total.value = Math.max(0, total.value - 1)
  }

  async function setEpisodeWatched(episodeId: number, watched: boolean) {
    const updated = await animeApi.setWatched(episodeId, watched)
    const index = episodes.value.findIndex((e) => e.id === episodeId)
    if (index >= 0) episodes.value[index] = { ...episodes.value[index], ...updated, watched }
    if (detail.value) {
      detail.value.watchedCount = episodes.value.filter((e) => e.watched).length
    }
  }

  function reset() {
    animes.value = []
    detail.value = null
    episodes.value = []
    listError.value = ''
    detailError.value = ''
  }

  return {
    animes,
    stats,
    total,
    query,
    listLoading,
    listError,
    statsError,
    detail,
    episodes,
    detailLoading,
    detailError,
    nowScreening,
    hasMore,
    progressOf,
    fetchStats,
    fetchList,
    loadMore,
    fetchDetail,
    fetchEpisodes,
    updateStatus,
    remove,
    setEpisodeWatched,
    reset,
  }
})
