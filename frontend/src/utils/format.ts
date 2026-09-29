/** 展示层格式化工具 —— 全部输出中文文案 */

/** 字节 → 人类可读（1024 进制，与 qBittorrent / mikan 口径一致） */
export function formatBytes(bytes?: number | null, fractionDigits = 1): string {
  if (bytes === null || bytes === undefined || !Number.isFinite(bytes)) return '—'
  if (bytes < 1024) return `${bytes} B`
  const units = ['KB', 'MB', 'GB', 'TB', 'PB']
  let value = bytes / 1024
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit += 1
  }
  return `${value.toFixed(value >= 100 ? 0 : fractionDigits)} ${units[unit]}`
}

/** 速度：字节/秒 */
export function formatSpeed(bytesPerSecond?: number | null): string {
  if (!bytesPerSecond || bytesPerSecond <= 0) return '—'
  return `${formatBytes(bytesPerSecond, 1)}/s`
}

/** 秒 → 1:23:45 / 12:34 */
export function formatDuration(seconds?: number | null): string {
  if (seconds === null || seconds === undefined || !Number.isFinite(seconds) || seconds < 0) {
    return '—'
  }
  const s = Math.floor(seconds % 60)
  const m = Math.floor((seconds / 60) % 60)
  const h = Math.floor(seconds / 3600)
  const pad = (n: number) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${m}:${pad(s)}`
}

/** 剩余时间 → 中文口语 */
export function formatEta(seconds?: number | null): string {
  if (seconds === null || seconds === undefined || !Number.isFinite(seconds) || seconds <= 0) {
    return '—'
  }
  if (seconds < 60) return `${Math.round(seconds)} 秒`
  if (seconds < 3600) return `${Math.round(seconds / 60)} 分钟`
  const h = Math.floor(seconds / 3600)
  const m = Math.round((seconds % 3600) / 60)
  return m > 0 ? `${h} 小时 ${m} 分` : `${h} 小时`
}

/** 0~1 → 百分比 */
export function formatPercent(value?: number | null, digits = 0): string {
  if (value === null || value === undefined || !Number.isFinite(value)) return '—'
  return `${(value * 100).toFixed(digits)}%`
}

/** 相对时间：刚刚 / 12 分钟前 / 3 天前 */
export function formatRelative(input?: string | number | null): string {
  if (!input) return '—'
  const time = typeof input === 'number' ? input : Date.parse(input)
  if (!Number.isFinite(time)) return '—'
  const diff = Date.now() - time
  if (diff < 0) return formatDateTime(time)
  const minute = 60_000
  const hour = 60 * minute
  const day = 24 * hour
  if (diff < minute) return '刚刚'
  if (diff < hour) return `${Math.floor(diff / minute)} 分钟前`
  if (diff < day) return `${Math.floor(diff / hour)} 小时前`
  if (diff < 30 * day) return `${Math.floor(diff / day)} 天前`
  return formatDate(time)
}

/** 2026-09-19 10:00 */
export function formatDateTime(input?: string | number | null): string {
  if (!input) return '—'
  const time = typeof input === 'number' ? input : Date.parse(input)
  if (!Number.isFinite(time)) return '—'
  const d = new Date(time)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(
    d.getMinutes(),
  )}`
}

/** 2026-09-19 */
export function formatDate(input?: string | number | null): string {
  if (!input) return '—'
  const time = typeof input === 'number' ? input : Date.parse(input)
  if (!Number.isFinite(time)) return '—'
  const d = new Date(time)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

const WEEKDAYS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

/** 1~7 → 周一…周日 */
export function formatWeekday(value?: number | null): string {
  if (!value) return '—'
  return WEEKDAYS[value - 1] ?? '—'
}

/** 集数：12 / 12.5 */
export function formatEpisode(no?: number | null): string {
  if (no === null || no === undefined) return '—'
  return Number.isInteger(no) ? String(no) : no.toFixed(1)
}

export function formatEpisodeRange(range?: string | null, no?: number | null): string {
  if (range) return `第 ${range} 集`
  if (no !== null && no !== undefined) return `第 ${formatEpisode(no)} 集`
  return '合集'
}

/** 播放进度描述：第 12 话 · 已看 8:00 / 24:00 */
export function formatProgressText(progressSeconds: number, durationSeconds?: number | null): string {
  if (!progressSeconds) return '未开始'
  if (durationSeconds) {
    return `${formatDuration(progressSeconds)} / ${formatDuration(durationSeconds)}`
  }
  return formatDuration(progressSeconds)
}

/** 状态令牌 → 中文 */
export const ANIME_STATUS_TEXT: Record<string, string> = {
  WATCHING: '在看',
  COMPLETED: '已看完',
  PAUSED: '搁置',
  DROPPED: '弃番',
  PLANNED: '想看',
}

export const EPISODE_STATUS_TEXT: Record<string, string> = {
  MISSING: '未下载',
  DOWNLOADING: '下载中',
  READY: '可播放',
  ERROR: '异常',
}

/** 下载状态 → 中文（qBittorrent state 全集，规格 5.2） */
export const TORRENT_STATE_TEXT: Record<string, string> = {
  error: '出错',
  missingFiles: '文件缺失',
  uploading: '做种中',
  pausedUP: '已完成 · 暂停',
  queuedUP: '排队做种',
  stalledUP: '做种中 · 无连接',
  checkingUP: '校验中',
  forcedUP: '做种中 · 强制',
  allocating: '分配空间',
  downloading: '下载中',
  metaDL: '获取元数据',
  pausedDL: '已暂停',
  queuedDL: '排队中',
  stalledDL: '等待做种',
  checkingDL: '校验中',
  forcedDL: '下载中 · 强制',
  checkingResumeData: '校验续传数据',
  moving: '移动文件',
  unknown: '未知状态',
}

export function torrentStateText(state?: string | null, fallback?: string | null): string {
  if (fallback) return fallback
  if (!state) return '未知状态'
  return TORRENT_STATE_TEXT[state] ?? state
}

/** 下载状态 → 语义色 */
export function torrentStateTone(state?: string | null): 'primary' | 'accent' | 'muted' | 'danger' {
  if (!state) return 'muted'
  if (state === 'error' || state === 'missingFiles') return 'danger'
  if (/UP$/.test(state) && state !== 'pausedUP') return 'accent'
  if (/DL$/.test(state) || state === 'downloading' || state === 'metaDL') return 'primary'
  return 'muted'
}

/** hh:mm:ss 时间戳，用于播放器 seek 参数 */
export function toSeekArgument(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds))
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(Math.floor(s / 3600))}:${pad(Math.floor((s / 60) % 60))}:${pad(s % 60)}`
}
