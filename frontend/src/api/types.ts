/**
 * 与后端 REST 契约一一对应的类型定义。
 * 依据 docs/01-技术规格.md 第 4 节。
 */

/** 统一响应体 */
export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
}

/** 分页响应体 */
export interface PageResult<T> {
  total: number
  page: number
  size: number
  list: T[]
}

export interface PageQuery {
  page?: number
  size?: number
}

/* ---------------- 番剧 ---------------- */

export type AnimeStatus = 'WATCHING' | 'COMPLETED' | 'PAUSED' | 'DROPPED' | 'PLANNED'

export interface Anime {
  id: number
  title: string
  originalTitle?: string | null
  bangumiId?: number | null
  mikanBangumiId?: number | null
  coverUrl?: string | null
  summary?: string | null
  totalEpisodes?: number
  airDate?: string | null
  airWeekday?: number | null
  status: AnimeStatus
  rating?: number | null
  tags?: string | null
  episodeCount?: number
  watchedCount?: number
  createdAt?: string
}

export interface AnimeDetail extends Anime {
  episodes?: Episode[]
}

export interface AnimeQuery extends PageQuery {
  keyword?: string
  status?: AnimeStatus | ''
}

export interface AnimePayload {
  title: string
  originalTitle?: string | null
  coverUrl?: string | null
  summary?: string | null
  totalEpisodes?: number
  airDate?: string | null
  airWeekday?: number | null
  status?: AnimeStatus
  rating?: number | null
  tags?: string | null
  mikanBangumiId?: number | null
  bangumiId?: number | null
}

export interface AnimeStats {
  total: number
  watching: number
  completed: number
  planned?: number
  paused?: number
  dropped?: number
  totalEpisodes: number
  watchedEpisodes: number
}

/* ---------------- 剧集 ---------------- */

export type EpisodeStatus = 'MISSING' | 'DOWNLOADING' | 'READY' | 'ERROR'

/** 默认播放方式：浏览器直接播 / 拉起 PotPlayer（规格 4.5） */
export type PlaybackMode = 'browser' | 'potplayer'

/** 「默认播放方式」偏好的三档（规格 4.5）：自动按字幕判断 / 始终浏览器 / 始终 PotPlayer */
export type PlaybackPreference = 'auto' | 'browser' | 'potplayer'

/** 偏好读写端点的响应体，GET 与 PUT 同形状 */
export interface PlayPreference {
  preference: PlaybackPreference
}

export interface Episode {
  id: number
  animeId: number
  episodeNo: number
  title?: string | null
  filePath?: string | null
  subtitlePath?: string | null
  fileSize?: number | null
  torrentHash?: string | null
  status: EpisodeStatus
  watched: boolean
  progressSeconds: number
  durationSeconds?: number | null
  /**
   * 这一集默认用哪种方式播。
   *
   * 由后端算（规格 4.5），前端不重算 —— 判定规则一旦有两处实现就会走偏。
   * 之所以是必填：少一个字段就会静默退回旧行为，那比报错更难查。
   */
  playbackMode: PlaybackMode
  /** 为什么是这个默认；没有特别理由时为空串 */
  playbackReason: string
}

/* ---------------- 资源 ---------------- */

export type ResourceSort = 'size' | 'date' | 'seeders'

export interface Resource {
  infoHash: string
  title: string
  subgroup?: string | null
  episodeNo?: number | null
  episodeRange?: string | null
  language?: string | null
  resolution?: string | null
  format?: string | null
  sizeBytes?: number | null
  sizeText?: string | null
  publishedAt?: string | null
  episodeUrl?: string | null
  torrentUrl?: string | null
  inLibrary?: boolean
}

export interface ResourceQuery extends PageQuery {
  keyword: string
  resolution?: string
  language?: string
  subgroup?: string
  sort?: ResourceSort
}

export interface SubgroupStat {
  subgroup: string
  count: number
}

export interface MagnetResult {
  infoHash: string
  magnet: string
}

export interface DownloadSubmitPayload {
  infoHash: string
  animeId?: number | null
  episodeNo?: number | null
  savePath?: string | null
}

export interface DownloadSubmitResult {
  torrentHash: string
  taskId: number
  message: string
}

/* ---------------- 下载 ---------------- */

export interface TorrentFile {
  index: number
  name: string
  size: number
  progress: number
  priority: number
  isSeed?: boolean
}

export interface DownloadTask {
  id: number
  torrentHash: string
  name: string
  animeId?: number | null
  progress: number
  state: string
  stateText?: string
  sizeBytes?: number | null
  downloadedBytes?: number | null
  downloadSpeed?: number | null
  eta?: number | null
  contentPath?: string | null
  savePath?: string | null
  imported?: boolean
  files?: TorrentFile[]
}

/** 归类请求体：把「下完了但没归属」的任务指到某部番剧下 */
export interface ClassifyPayload {
  animeId: number
}

/**
 * 同步入库 / 归类的结果。
 *
 * 这里以前写的是 `{ imported: number; message: string }`，而后端返回的是整个任务对象：
 * `message` 永远是 undefined，页面就退化成写死的「已同步到剧集表」；
 * `imported` 拿到的是「是否已入库」的布尔值，跟「登记了几集」根本不是一回事。
 * 现在字段名跟后端 ImportResultDTO 对齐。
 */
export interface ImportResult {
  torrentHash: string
  animeId?: number | null
  animeTitle?: string | null
  /** 本次真正登记/更新的剧集数；跳过时为 0 */
  importedEpisodes: number
  /** true 表示这次什么都没登记，原因看 message */
  skipped: boolean
  message: string
}

/* ---------------- 播放 ---------------- */

export interface PlayStatus {
  available: boolean
  playerPath?: string | null
  message?: string
}

export interface PlayResult {
  success: boolean
  playerPath?: string | null
  filePath?: string | null
  message?: string
}

/* ---------------- 订阅 ---------------- */

export interface Subscription {
  id: number
  animeId?: number | null
  animeTitle?: string | null
  mikanBangumiId?: number | null
  subgroupId?: number | null
  subgroupName?: string | null
  keyword?: string | null
  resolutionPrefer?: string | null
  languagePrefer?: string | null
  autoDownload: boolean
  enabled: boolean
  lastCheckAt?: string | null
  lastSeenHash?: string | null
}

export interface SubscriptionPayload {
  animeId?: number | null
  mikanBangumiId?: number | null
  subgroupId?: number | null
  keyword?: string | null
  resolutionPrefer?: string | null
  languagePrefer?: string | null
  autoDownload?: boolean
  enabled?: boolean
}

/* ---------------- AI ---------------- */

export type ConfirmStatus = 'pending' | 'running' | 'done' | 'cancelled' | 'failed'

/** 一个等用户点确认的破坏性动作。参数不在前端 —— 后端执行时只看它自己存的那一份 */
export interface PendingConfirm {
  id: string
  action: string
  summary: string
  expiresAt?: number | null
  status: ConfirmStatus
  /** 执行完的结果文案，或失败原因 */
  message?: string
}

export interface ConfirmResult {
  success: boolean
  message: string
}

export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  steps?: ToolStep[]
  confirms?: PendingConfirm[]
  error?: boolean
  createdAt: number
  streaming?: boolean
}

export interface ToolStep {
  id: string
  name: string
  label: string
  args?: Record<string, unknown>
  status: 'running' | 'done' | 'error'
  result?: string
}

export type AiStreamEvent =
  | { type: 'text'; content: string }
  | { type: 'tool'; name: string; args?: Record<string, unknown>; result?: string }
  | { type: 'confirm'; id: string; action: string; summary: string }
  | { type: 'done' }
  | { type: 'error'; message: string }

/* ---------------- 系统 ---------------- */

export type HealthState = 'UP' | 'DOWN' | 'DEGRADED' | 'UNKNOWN'

export interface HealthItem {
  name: string
  key?: string
  state: HealthState
  detail?: string | null
  latencyMs?: number | null
}

export interface SystemHealth {
  checkedAt?: string
  items?: HealthItem[]
  [key: string]: unknown
}

export interface SystemConfig {
  [key: string]: unknown
}

export interface AiFilterResult {
  keyword?: string
  resolution?: string
  language?: string
  subgroup?: string
  sort?: ResourceSort
  explain?: string
}
