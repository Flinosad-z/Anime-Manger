import type { Episode, PlaybackMode, PlaybackPreference } from '@/api/types'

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

/* ============================================================
   默认播放方式的偏好（规格 4.5 / 7.5）
   三档：自动（按字幕判断）是第一档，也是这个开关出现之前的行为。
   以后要加档只在这张表里加一项，按钮与菜单结构不动。
   ============================================================ */

export interface PlaybackPreferenceOption {
  value: PlaybackPreference
  /** 菜单里的完整说法 */
  label: string
  /** 页头按钮上的短名（按钮旁边还有两个操作按钮，放不下完整说法） */
  short: string
  /** 选完之后给用户的一句回执，说清这一档意味着什么 */
  hint: string
}

export const PLAYBACK_PREFERENCES: PlaybackPreferenceOption[] = [
  {
    value: 'auto',
    label: '自动（按字幕判断）',
    short: '自动',
    hint: '有外接字幕的集走 PotPlayer，其余走浏览器',
  },
  {
    value: 'browser',
    label: '始终浏览器播放',
    short: '浏览器',
    hint: '有外接字幕的集也不显示字幕',
  },
  {
    value: 'potplayer',
    label: '始终 PotPlayer',
    short: 'PotPlayer',
    hint: '所有集都拉起本机的 PotPlayer',
  },
]

/**
 * 偏好对应的菜单说法。
 *
 * 认不得的值回 `auto` 那一项，而不是空串 —— 一个空白的按钮比一个偏保守默认值的按钮更糟：
 * 用户会以为这个功能坏了，而实际上只是后端给了个新档位。
 */
export function preferenceLabelOf(preference: PlaybackPreference | null | undefined): string {
  const hit = PLAYBACK_PREFERENCES.find((p) => p.value === preference) ?? PLAYBACK_PREFERENCES[0]
  return hit.label
}

/** 偏好对应的按钮短名，与 preferenceLabelOf 同一套兜底 */
export function preferenceShortOf(preference: PlaybackPreference | null | undefined): string {
  const hit = PLAYBACK_PREFERENCES.find((p) => p.value === preference) ?? PLAYBACK_PREFERENCES[0]
  return hit.short
}

/**
 * 只放行那三档，且**不做大小写/空白归一化**。
 *
 * 后端的校验是不区分大小写的；这里严格一些是**故意**的：值的生产者只有本文件那张常量表，
 * 多认一种写法只会多一条从没被走到的分支。演示模式照这份严格版拒绝，
 * 于是演示比真后端更严 —— 「演示不能比真后端乐观」允许的方向。
 */
export function isValidPreference(value: unknown): value is PlaybackPreference {
  return PLAYBACK_PREFERENCES.some((p) => p.value === value)
}
