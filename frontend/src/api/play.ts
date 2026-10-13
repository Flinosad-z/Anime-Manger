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
   * 记进度。片长只有拿得到（`<video>.duration` 是有限正数）时才传 ——
   * 传 0 或 NaN 会让后端的「进度达到片长 95% 即已看」算出乱七八糟的结果，
   * 而 null 会被后端当成「这次没带片长」，只更新进度。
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
