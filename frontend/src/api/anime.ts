import { del, get, patch, post, put } from './request'
import type {
  Anime,
  AnimeDetail,
  AnimePayload,
  AnimeQuery,
  AnimeStats,
  AnimeStatus,
  Episode,
  PageResult,
} from './types'

/* 番剧库 — 规格 4.1 / 4.2 */

export const animeApi = {
  list(query: AnimeQuery = {}) {
    return get<PageResult<Anime>>('/animes', {
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      page: query.page ?? 1,
      size: query.size ?? 24,
    })
  },

  detail(id: number) {
    return get<AnimeDetail>(`/animes/${id}`)
  },

  create(payload: AnimePayload) {
    return post<Anime>('/animes', payload)
  },

  update(id: number, payload: Partial<AnimePayload>) {
    return put<Anime>(`/animes/${id}`, payload)
  },

  remove(id: number) {
    return del<boolean>(`/animes/${id}`)
  },

  updateStatus(id: number, status: AnimeStatus) {
    return patch<Anime>(`/animes/${id}/status`, { status })
  },

  stats() {
    return get<AnimeStats>('/animes/stats')
  },

  episodes(animeId: number) {
    return get<Episode[]>(`/animes/${animeId}/episodes`)
  },

  setWatched(episodeId: number, watched: boolean) {
    return patch<Episode>(`/episodes/${episodeId}/watched`, { watched })
  },
}
