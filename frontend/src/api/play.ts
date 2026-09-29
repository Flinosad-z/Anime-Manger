import { get, post, put } from './request'
import type { PlayResult, PlayStatus } from './types'

/* 播放 — 规格 4.5 */

export const playApi = {
  playEpisode(episodeId: number) {
    return post<PlayResult>(`/play/episode/${episodeId}`)
  },

  playFile(filePath: string, seek?: number) {
    return post<PlayResult>('/play/file', { filePath, seek: seek ?? null })
  },

  saveProgress(episodeId: number, progressSeconds: number) {
    return put<unknown>(`/play/episode/${episodeId}/progress`, { progressSeconds })
  },

  status() {
    return get<PlayStatus>('/play/status')
  },
}
