import type { AnimeStatus, EpisodeStatus } from '@/api/types'
import { torrentStateTone } from './format'

export type Tone = 'primary' | 'accent' | 'gold' | 'danger' | 'info' | 'muted'

export const ANIME_STATUS_TONE: Record<AnimeStatus, Tone> = {
  WATCHING: 'primary',
  COMPLETED: 'accent',
  PAUSED: 'gold',
  DROPPED: 'danger',
  PLANNED: 'info',
}

export const EPISODE_STATUS_TONE: Record<EpisodeStatus, Tone> = {
  MISSING: 'muted',
  DOWNLOADING: 'primary',
  READY: 'accent',
  ERROR: 'danger',
}

export { torrentStateTone }

/**
 * 「这个任务下完了没有」——必须和后端用同一套判据。
 *
 * 后端 `QBittorrentClient.isCompleted(state)` 只看 state，不看 progress，
 * 因为种子可能因为「有文件没勾选」而停在 0.99x，实际状态已经是 uploading。
 * 前端以前各处写的是 `progress >= 1`，于是这类任务会出现：
 * 后端愿意把它入库，前端却把「同步入库」按钮置灰、也不把它列进「未归类」，
 * 用户根本点不到那个按钮 —— 又是「两边对同一件事理解不一致，还不报错」。
 *
 * 状态取值见 qBittorrent 的 torrents/info，这里与后端保持同一份清单。
 */
const COMPLETED_STATES = [
  'uploading',
  'pausedup',
  'queuedup',
  'stalledup',
  'checkingup',
  'forcedup',
]

export function downloadCompleted(state?: string | null): boolean {
  return state ? COMPLETED_STATES.includes(state.toLowerCase()) : false
}

/** 依赖健康状态 → 色调 */
export function healthTone(state: string): Tone {
  if (state === 'UP') return 'accent'
  if (state === 'DEGRADED') return 'gold'
  if (state === 'DOWN') return 'danger'
  return 'muted'
}

export const HEALTH_TEXT: Record<string, string> = {
  UP: '正常',
  DEGRADED: '降级',
  DOWN: '不可用',
  UNKNOWN: '未知',
}
