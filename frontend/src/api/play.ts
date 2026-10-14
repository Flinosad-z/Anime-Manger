import { get, post, put } from './request'
import type { PlayPreference, PlaybackPreference, PlayResult, PlayStatus } from './types'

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

  /** 读「默认播放方式」偏好（规格 4.5） */
  preference() {
    return get<PlayPreference>('/play/preference')
  },

  /**
   * 设「默认播放方式」偏好。非法值后端回 `code=400`，这里会抛 `ApiError` ——
   * 调用方要把 message 直接给用户看，别吞掉。
   */
  setPreference(preference: PlaybackPreference) {
    return put<PlayPreference>('/play/preference', { preference })
  },

  status() {
    return get<PlayStatus>('/play/status')
  },
}
