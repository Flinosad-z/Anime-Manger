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

  /**
   * 记进度。片长只有是有限正数时才带上，其余一律当「这次没带片长」传 `null` ——
   * 后端便只更新进度、不动库里已存的片长；那条「进度达到片长 95% 即已看」的判定
   * 仍会按库里已有的片长算，并没有被跳过。
   */
  saveProgress(episodeId: number, progressSeconds: number, durationSeconds?: number) {
    const duration =
      durationSeconds != null && Number.isFinite(durationSeconds) && durationSeconds > 0
        ? Math.round(durationSeconds)
        : null
    return put<unknown>(`/play/episode/${episodeId}/progress`, {
      progressSeconds: Math.round(progressSeconds),
      durationSeconds: duration,
    })
  },

  status() {
    return get<PlayStatus>('/play/status')
  },
}
