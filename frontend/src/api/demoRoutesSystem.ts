import type { Subscription } from './types'
import { isValidPreference } from '@/utils/playback'
import { demoDelay, demoState, fail, ok, parseBody, setDemoPlayPreference } from './demoStore'
import { demoHealth } from './demoData'
import { findEpisode, type DemoRoute } from './demoHelpers'

/* ---------------- 播放、订阅、系统、AI 会话 ---------------- */

const POTPLAYER = 'C:\\Program Files\\DAUM\\PotPlayer\\PotPlayerMini64.exe'

export const systemRoutes: DemoRoute[] = [
  /* 播放 */
  [
    'GET',
    /^\/play\/status$/,
    () => ok({ available: true, playerPath: POTPLAYER, message: 'PotPlayer 可用' }),
  ],
  [
    'POST',
    /^\/play\/episode\/(\d+)$/,
    ({ params }) => {
      const ep = findEpisode(Number(params[0]))
      if (!ep) return fail('未找到该剧集', 404)
      if (ep.status !== 'READY') return fail('该集尚未下载完成，无法播放', 409)
      return ok({
        success: true,
        playerPath: POTPLAYER,
        filePath: ep.filePath,
        message: `已启动播放：第${ep.episodeNo}话`,
      })
    },
  ],
  [
    'POST',
    /^\/play\/file$/,
    ({ body }) => {
      const { filePath } = parseBody<{ filePath: string }>(body)
      if (!filePath) return fail('缺少文件路径', 400)
      return ok({ success: true, filePath, message: '已启动播放' })
    },
  ],
  [
    'PUT',
    /^\/play\/episode\/(\d+)\/progress$/,
    ({ params, body }) => {
      const ep = findEpisode(Number(params[0]))
      if (!ep) return fail('未找到该剧集', 404)
      const { progressSeconds, durationSeconds } = parseBody<{
        progressSeconds: number
        durationSeconds?: number | null
      }>(body)
      ep.progressSeconds = progressSeconds ?? 0
      // 存储判据与后端 EpisodeService.updateProgress 完全一致：进度总是写，
      // 片长只有拿到正数才写（传 0 / null 时保留已有的，不抹掉）。
      // 注意：演示模式**没有**实现后端那条「进度达到片长 95% 自动标记已看」的计算，
      // 所以存下片长并不等于演示里会出现「自动已看」——两件事，别混。
      if (durationSeconds != null && durationSeconds > 0) ep.durationSeconds = durationSeconds
      return ok(ep)
    },
  ],

  /* 默认播放方式偏好（与真后端同形状、同判据） */
  ['GET', /^\/play\/preference$/, () => ok({ preference: demoState.playPreference })],
  [
    'PUT',
    /^\/play\/preference$/,
    ({ body }) => {
      const { preference } = parseBody<{ preference?: unknown }>(body)
      if (!isValidPreference(preference)) {
        return fail('播放方式只能是 auto / browser / potplayer', 400)
      }
      setDemoPlayPreference(preference)
      return ok({ preference })
    },
  ],

  /* 订阅 */
  ['GET', /^\/subscriptions$/, () => ok([...demoState.subscriptions])],
  [
    'POST',
    /^\/subscriptions$/,
    ({ body }) => {
      const payload = parseBody<Partial<Subscription>>(body)
      const anime = demoState.animes.find((a) => a.id === payload.animeId)
      const sub: Subscription = {
        id: demoState.nextSubId++,
        animeId: payload.animeId ?? null,
        animeTitle: anime?.title ?? '未关联番剧',
        mikanBangumiId: payload.mikanBangumiId ?? null,
        subgroupId: payload.subgroupId ?? null,
        subgroupName: payload.subgroupName ?? null,
        keyword: payload.keyword ?? null,
        resolutionPrefer: payload.resolutionPrefer ?? '1080p',
        languagePrefer: payload.languagePrefer ?? '简体',
        autoDownload: payload.autoDownload ?? true,
        enabled: payload.enabled ?? true,
        lastCheckAt: null,
        lastSeenHash: null,
      }
      demoState.subscriptions.unshift(sub)
      return ok(sub)
    },
  ],
  [
    'PUT',
    /^\/subscriptions\/(\d+)$/,
    ({ params, body }) => {
      const sub = demoState.subscriptions.find((s) => s.id === Number(params[0]))
      if (!sub) return fail('未找到该订阅', 404)
      Object.assign(sub, parseBody<Partial<Subscription>>(body))
      return ok(sub)
    },
  ],
  [
    'DELETE',
    /^\/subscriptions\/(\d+)$/,
    ({ params }) => {
      demoState.subscriptions = demoState.subscriptions.filter((s) => s.id !== Number(params[0]))
      return ok(true)
    },
  ],
  [
    'POST',
    /^\/subscriptions\/(\d+)\/check$/,
    async ({ params }) => {
      await demoDelay(640)
      const sub = demoState.subscriptions.find((s) => s.id === Number(params[0]))
      if (!sub) return fail('未找到该订阅', 404)
      sub.lastCheckAt = new Date().toISOString()
      return ok({ found: 1, submitted: sub.autoDownload ? 1 : 0, message: '发现 1 个新资源' })
    },
  ],

  /* 系统 */
  [
    'GET',
    /^\/system\/health$/,
    async () => {
      await demoDelay(600)
      return ok({ checkedAt: new Date().toISOString(), items: demoHealth() })
    },
  ],
  [
    'GET',
    /^\/system\/config$/,
    () =>
      ok({
        mikan: {
          'primary-domain': 'https://mikanani.me',
          'fallback-domain': 'https://mikanime.tv',
          // 与真后端的形状保持一致：mikan 分组也有 proxy（见 SystemConfigDTO.Mikan）
          proxy: 'http://127.0.0.1:7890',
        },
        qbittorrent: {
          url: 'http://127.0.0.1:8081',
          username: 'admin',
          password: '******',
          category: '智能番剧库',
          'save-path': 'D:/Anime',
        },
        player: { 'potplayer-path': '', 'extra-args': '' },
        bangumi: { enabled: true, timeout: '8s', proxy: '', 'user-agent': 'SmartAnimeLibrary/1.0' },
        subscription: { enabled: true, cron: '0 0 */6 * * ?' },
        ai: {
          'base-url': 'https://api.deepseek.com',
          'api-key': 'sk-****************',
          model: 'deepseek-flash',
          timeout: '30s',
        },
      }),
  ],

  /* AI 会话历史 */
  ['GET', /^\/ai\/history\/[^/]+$/, () => ok([])],
  ['DELETE', /^\/ai\/history\/[^/]+$/, () => ok(true)],
]
