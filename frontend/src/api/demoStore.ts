import type { Anime, DownloadTask, Episode, PlaybackPreference, Subscription } from './types'
import { demoAnimes, demoDownloads, demoEpisodes, demoSubscriptions } from './demoData'

/* ============================================================
   演示模式：后端未就绪时，由本地数据应答，保证界面完全可看。
   所有响应体都走与真实接口一致的 {code,message,data} 信封，
   因此拦截器与页面的解包逻辑完全一致。
   ============================================================ */

export type DemoMode = 'auto' | 'on' | 'off'

const STORAGE_KEY = 'smart-anime:demo-mode'

function readStored(): DemoMode | null {
  try {
    const v = localStorage.getItem(STORAGE_KEY)
    return v === 'auto' || v === 'on' || v === 'off' ? v : null
  } catch {
    return null
  }
}

let mode: DemoMode = readStored() ?? (import.meta.env.VITE_DEMO_MODE === 'false' ? 'off' : 'auto')

/** 演示模式是否已经因后端不可达而被自动激活 */
let autoActivated = false

export function getDemoMode(): DemoMode {
  return mode
}

export function isDemoActive(): boolean {
  return mode === 'on' || (mode === 'auto' && autoActivated)
}

export function setDemoMode(next: DemoMode): void {
  mode = next
  autoActivated = mode === 'on'
  try {
    localStorage.setItem(STORAGE_KEY, next)
  } catch {
    /* 忽略存储失败 */
  }
}

/** 由拦截器在首次网络错误时调用；返回 true 表示「已接管」 */
export function activateAutoDemo(): boolean {
  if (mode !== 'auto' || autoActivated) return false
  autoActivated = true
  return true
}

export function isAutoActivated(): boolean {
  return autoActivated
}

/* ---------------- 可变状态（让演示数据「活着」） ---------------- */

const state = {
  animes: [...demoAnimes] as Anime[],
  downloads: [...demoDownloads] as DownloadTask[],
  subscriptions: [...demoSubscriptions] as Subscription[],
  /** 演示模式的偏好在内存里，见 setDemoPlayPreference 的说明 */
  playPreference: 'auto' as PlaybackPreference,
  episodes: new Map<number, Episode[]>(),
  lastTick: Date.now(),
  nextAnimeId: 100,
  nextSubId: 100,
}

function episodesOf(animeId: number): Episode[] {
  let list = state.episodes.get(animeId)
  if (!list) {
    list = demoEpisodes(animeId, state.playPreference)
    state.episodes.set(animeId, list)
  }
  return list
}

/** 按流逝时间推进下载进度，模拟实时轮询 */
export function tickDownloads(): void {
  const now = Date.now()
  const elapsed = Math.min((now - state.lastTick) / 1000, 30)
  state.lastTick = now
  for (const task of state.downloads) {
    if (task.state !== 'downloading' || task.progress >= 1) continue
    const size = task.sizeBytes ?? 1
    const speed = task.downloadSpeed || 4_194_304
    const gained = (speed * elapsed) / size
    task.progress = Math.min(1, task.progress + gained)
    task.downloadedBytes = Math.round(size * task.progress)
    task.eta = task.progress < 1 ? Math.round(((1 - task.progress) * size) / speed) : null
    if (task.progress >= 1) {
      task.state = 'uploading'
      task.stateText = '做种中'
      task.downloadSpeed = 0
      task.eta = null
      // 只有已经关联番剧的任务才会自动入库。没关联的任务在真后端里永远不会变成
      // imported —— 这里跟着一起不置位，否则演示模式会给人一种「下完就自动归好了」的错觉，
      // 而这正是用户真实遇到的那个「下完了、库里却没有」的场景。
      task.imported = task.animeId != null
    }
  }
}

/* ---------------- 工具 ---------------- */

export function ok<T>(data: T) {
  return { code: 0, message: 'ok', data }
}

export function fail(message: string, code = 500) {
  return { code, message, data: null }
}

export function paginate<T>(list: T[], page = 1, size = 20) {
  const p = Math.max(1, Number(page) || 1)
  const s = Math.max(1, Number(size) || 20)
  return { total: list.length, page: p, size: s, list: list.slice((p - 1) * s, p * s) }
}

export function parseBody<T>(data: unknown): T {
  if (typeof data === 'string') {
    try {
      return JSON.parse(data) as T
    } catch {
      return {} as T
    }
  }
  return (data ?? {}) as T
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

/** 演示模式下统一加一点延迟，让骨架屏能被看到 */
export async function demoDelay(ms = 320): Promise<void> {
  await sleep(ms)
}

/**
 * 改演示模式的偏好。
 *
 * 两件事，缺一样都会出问题：
 *
 * 1. **偏好只存在内存里** —— 演示模式没有后端可持久化，刷新页面就回到 auto。
 *    这比真后端**悲观**（真后端的偏好活过一次重启），故意如此：演示里不能演成
 *    「已经存下来了」。
 * 2. **必须清掉剧集缓存** —— 剧集是按当时的偏好算好之后缓存的，不清就会出现
 *    「设了但界面没变」。那正是这个功能最容易出、也最难查的症状。
 */
export function setDemoPlayPreference(preference: PlaybackPreference): void {
  state.playPreference = preference
  state.episodes.clear()
}

export { state as demoState, episodesOf }
