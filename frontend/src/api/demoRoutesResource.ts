import type { DownloadTask, ImportResult } from './types'
import { demoDelay, demoState, fail, ok, paginate, parseBody, tickDownloads } from './demoStore'
import { demoResources } from './demoData'
import { applyFilters, demoFiles, filterDemo, type DemoRoute } from './demoHelpers'
import { downloadCompleted } from '@/utils/status'

/* ---------------- 资源搜索与下载 ---------------- */

export const resourceRoutes: DemoRoute[] = [
  [
    'GET',
    /^\/resources\/subgroups$/,
    ({ query }) => {
      const keyword = String(query.keyword ?? '').trim()
      const pool = keyword ? filterDemo(keyword) : demoResources
      const map = new Map<string, number>()
      for (const r of pool) {
        const key = r.subgroup ?? '未知字幕组'
        map.set(key, (map.get(key) ?? 0) + 1)
      }
      return ok([...map.entries()].map(([subgroup, count]) => ({ subgroup, count })))
    },
  ],
  [
    'GET',
    /^\/resources\/search$/,
    async ({ query }) => {
      const keyword = String(query.keyword ?? '').trim()
      if (!keyword) return fail('请输入搜索关键词', 400)
      await demoDelay(520)
      const list = applyFilters(filterDemo(keyword), query)
      return ok(paginate(list, Number(query.page) || 1, Number(query.size) || 20))
    },
  ],
  [
    'GET',
    /^\/resources\/([a-fA-F0-9]{6,})\/magnet$/,
    ({ params }) =>
      ok({
        infoHash: params[0],
        magnet: `magnet:?xt=urn:btih:${params[0]}&dn=${encodeURIComponent(
          demoResources[0].title,
        )}&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce`,
      }),
  ],
  [
    'POST',
    /^\/resources\/download$/,
    async ({ body }) => {
      await demoDelay(420)
      const payload = parseBody<{ infoHash: string; animeId?: number }>(body)
      const infoHash = payload.infoHash
      if (demoState.downloads.some((d) => d.torrentHash === infoHash)) {
        return fail('该资源已在下载列表中', 409)
      }
      const res = demoResources.find((r) => r.infoHash === infoHash)
      const task: DownloadTask = {
        id: demoState.downloads.length + 1,
        torrentHash: infoHash,
        name: res?.title ?? '未知资源',
        animeId: payload.animeId ?? (res?.inLibrary ? demoState.animes[0].id : null),
        progress: 0,
        state: 'downloading',
        stateText: '下载中',
        sizeBytes: res?.sizeBytes ?? 1_073_741_824,
        downloadedBytes: 0,
        downloadSpeed: 6_291_456,
        eta: 3600,
        contentPath: 'D:\\Anime\\新番剧',
        savePath: 'D:\\Anime',
        imported: false,
        files: [],
      }
      demoState.downloads.unshift(task)
      return ok({ torrentHash: infoHash, taskId: task.id, message: '已提交到 qBittorrent' })
    },
  ],

  /* ---------------- 下载任务 ---------------- */
  [
    'GET',
    /^\/downloads$/,
    () => {
      tickDownloads()
      return ok([...demoState.downloads])
    },
  ],
  [
    'GET',
    /^\/downloads\/([a-fA-F0-9]{6,})$/,
    ({ params }) => {
      tickDownloads()
      const task = demoState.downloads.find((d) => d.torrentHash === params[0])
      if (!task) return fail('未找到该下载任务', 404)
      return ok({ ...task, files: demoFiles(task) })
    },
  ],
  [
    'POST',
    /^\/downloads\/([a-fA-F0-9]{6,})\/sync$/,
    ({ params }) => {
      const task = demoState.downloads.find((d) => d.torrentHash === params[0])
      if (!task) return fail('未找到该下载任务', 404)
      return ok(demoImportResult(task))
    },
  ],
  [
    'POST',
    /^\/downloads\/([a-fA-F0-9]{6,})\/classify$/,
    ({ params, body }) => {
      const task = demoState.downloads.find((d) => d.torrentHash === params[0])
      if (!task) return fail('未找到该下载任务', 404)
      const payload = parseBody<{ animeId: number }>(body)
      const anime = demoState.animes.find((a) => a.id === payload.animeId)
      if (!anime) return fail(`番剧不存在：${payload.animeId}`, 404)
      task.animeId = anime.id
      return ok(demoImportResult(task))
    },
  ],
  [
    'DELETE',
    /^\/downloads\/([a-fA-F0-9]{6,})$/,
    ({ params }) => {
      demoState.downloads = demoState.downloads.filter((d) => d.torrentHash !== params[0])
      return ok(true)
    },
  ],
  // 只清本地记录。演示模式里没有「qBittorrent 删不掉」这回事，
  // 但这条路由必须存在 —— 否则真环境走这条路时，演示模式会答「未实现该接口」
  [
    'POST',
    /^\/downloads\/([a-fA-F0-9]{6,})\/forget$/,
    ({ params }) => {
      demoState.downloads = demoState.downloads.filter((d) => d.torrentHash !== params[0])
      return ok(true)
    },
  ],
]

/* ============================================================
   入库结果 — 演示模式的判定顺序必须与后端一致
   ------------------------------------------------------------
   这里以前返回的是写死的 { imported: 1, message: '已同步 1 个剧集' }，
   于是前端类型、乃至页面上那句「已同步到剧集表」都是照着这个假数据写的，
   而真后端从来没这么答过。演示数据可以更漂亮，但不能比真后端更乐观。
   ============================================================ */

export function demoImportResult(task: DownloadTask): ImportResult {
  const anime = demoState.animes.find((a) => a.id === task.animeId)
  if (!anime) {
    return {
      torrentHash: task.torrentHash,
      animeId: null,
      animeTitle: null,
      importedEpisodes: 0,
      skipped: true,
      message: '未关联番剧，这次没有登记任何剧集。请先用「归类」把它归到一部番剧下，再入库。',
    }
  }
  if (task.imported) {
    return {
      torrentHash: task.torrentHash,
      animeId: anime.id,
      animeTitle: anime.title,
      importedEpisodes: 0,
      skipped: true,
      message: '该任务此前已经入库过，本次没有新增剧集。已经登记过的剧集不会因归属变更自动迁移，需要的话请手动调整。',
    }
  }
  // 后端判「下完了没有」看的是 state 而不是 progress，演示模式也必须一样，
  // 否则演示里能走通的路径，真后端下可能被一句「还没下载完成」挡回去
  if (!downloadCompleted(task.state)) {
    return {
      torrentHash: task.torrentHash,
      animeId: anime.id,
      animeTitle: anime.title,
      importedEpisodes: 0,
      skipped: true,
      message: '任务还没下载完成，这次没有登记剧集。等它下完会自动入库，也可以下完后再点一次「同步入库」。',
    }
  }
  const videos = demoFiles(task).filter((f) => /\.(mkv|mp4|avi|ts|webm)$/i.test(f.name))
  task.imported = true
  if (!videos.length) {
    return {
      torrentHash: task.torrentHash,
      animeId: anime.id,
      animeTitle: anime.title,
      importedEpisodes: 0,
      skipped: true,
      message: '这个任务里没有视频文件，没有可登记的剧集。',
    }
  }
  return {
    torrentHash: task.torrentHash,
    animeId: anime.id,
    animeTitle: anime.title,
    importedEpisodes: videos.length,
    skipped: false,
    message: `已登记 ${videos.length} 集到《${anime.title}》。`,
  }
}
