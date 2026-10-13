import type { Episode, PlaybackMode } from '@/api/types'

/* ============================================================
   播放方式的常量表与地址工具（规格 4.5 / 7.5）
   以后新增播放方式只在这张表里加一项，按钮与列表结构不动。
   ============================================================ */

export interface PlaybackMethod {
  mode: PlaybackMode
  label: string
  /** AppIcon 里的名字，写错会静默退化成 info 图标，所以下面两个必须是真实存在的 */
  icon: string
}

export const PLAYBACK_METHODS: PlaybackMethod[] = [
  { mode: 'browser', label: '浏览器播放', icon: 'play-circle' },
  { mode: 'potplayer', label: '在 PotPlayer 中打开', icon: 'external' },
]

export function methodLabel(mode: PlaybackMode): string {
  return PLAYBACK_METHODS.find((m) => m.mode === mode)?.label ?? '播放'
}

/**
 * 这一集默认用哪种方式播。
 *
 * 后端已经算好（规格 4.5），这里只是读。字段缺失说明后端还没跟上（旧 jar 还在跑）——
 * 这时退回 PotPlayer，也就是这个功能上线之前的行为，不会比原来更坏；
 * 反过来默认浏览器则会让用户点一下就看到一个打不开的播放页。
 */
export function playbackModeOf(episode: Episode): PlaybackMode {
  return episode.playbackMode ?? 'potplayer'
}

/** 浏览器播放页的地址 */
export function watchRoute(animeId: number, episodeId: number) {
  return { name: 'watch', params: { animeId: String(animeId), episodeId: String(episodeId) } }
}

/** <video> 的 src：同源相对路径，开发态由 Vite 代理转给后端 */
export function streamUrl(episodeId: number): string {
  return `/api/play/stream/${episodeId}`
}

/**
 * 浏览器多半打不开的封装，只用于在菜单里给一句提示。
 * 不参与判定 —— 容器扩展名不是「能不能播」的判据（规格 4.5）。
 */
export function containerHint(episode: Episode): string {
  const path = (episode.filePath ?? '').toLowerCase()
  return path.endsWith('.mkv') || path.endsWith('.avi') ? 'MKV/AVI 封装，浏览器多半打不开' : ''
}

/**
 * MediaError.code 的中文说法。
 *
 * code 是浏览器唯一告诉我们的事，它到此为止了 —— message 在 Chrome 里基本是空串。
 * 所以这里只能说到「格式或编码不被支持」，不能替浏览器编一个更具体的原因（规格 4.5）。
 */
const MEDIA_ERROR_TEXT: Record<number, string> = {
  1: '取回被中止',
  2: '网络错误',
  3: '解码错误',
  4: '源不支持（封装或编码浏览器不认）',
}

export function describeMediaError(code: number): string {
  return MEDIA_ERROR_TEXT[code] ?? `未知错误（code ${code}）`
}
