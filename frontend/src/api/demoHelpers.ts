import type { Anime, AnimeStatus, DownloadTask, Episode, Resource } from './types'
import { demoState, episodesOf } from './demoStore'
import { demoResources } from './demoData'

/* ============================================================
   演示路由共用的类型与工具
   ============================================================ */

export interface Ctx {
  params: string[]
  query: Record<string, unknown>
  body: unknown
}

export type Handler = (ctx: Ctx) => unknown

/** 演示路由表的一行：方法 + 路径正则 + 处理函数 */
export type DemoRoute = [string, RegExp, Handler]

export function stats() {
  const total = demoState.animes.length
  const by = (s: AnimeStatus) => demoState.animes.filter((a) => a.status === s).length
  return {
    total,
    watching: by('WATCHING'),
    completed: by('COMPLETED'),
    planned: by('PLANNED'),
    paused: by('PAUSED'),
    dropped: by('DROPPED'),
    totalEpisodes: demoState.animes.reduce((s, a) => s + (a.episodeCount ?? 0), 0),
    watchedEpisodes: demoState.animes.reduce((s, a) => s + (a.watchedCount ?? 0), 0),
  }
}

export function withCounts(anime: Anime): Anime {
  const eps = episodesOf(anime.id)
  if (!eps.length) return anime
  return {
    ...anime,
    episodeCount: eps.length,
    watchedCount: eps.filter((e) => e.watched).length,
    totalEpisodes: anime.totalEpisodes || eps.length,
  }
}

export function* collectEpisodes(): Generator<Episode[]> {
  for (const list of demoState.episodes.values()) yield list
}

export function findEpisode(id: number): Episode | undefined {
  for (const list of collectEpisodes()) {
    const ep = list.find((e) => e.id === id)
    if (ep) return ep
  }
  return undefined
}

/** 演示库里只有一部件品的资源，关键词不命中时退回全量，避免永远搜不到东西 */
export function filterDemo(keyword: string): Resource[] {
  const k = keyword.toLowerCase()
  const hit = demoResources.filter((r) => r.title.toLowerCase().includes(k))
  return hit.length ? hit : demoResources
}

export function applyFilters(list: Resource[], query: Record<string, unknown>): Resource[] {
  const resolution = String(query.resolution ?? '')
  const language = String(query.language ?? '')
  const subgroup = String(query.subgroup ?? '')
  const sort = String(query.sort ?? '')
  const out = list.filter(
    (r) =>
      (!resolution || r.resolution === resolution) &&
      (!language || (r.language ?? '').includes(language)) &&
      (!subgroup || subgroupMatches(subgroup, r.subgroup)),
  )
  if (sort === 'size') return [...out].sort((a, b) => (b.sizeBytes ?? 0) - (a.sizeBytes ?? 0))
  if (sort === 'date')
    return [...out].sort((a, b) => (b.publishedAt ?? '').localeCompare(a.publishedAt ?? ''))
  return [...out]
}

/**
 * 字幕组匹配：先精确，再退化为互相包含。
 *
 * 与后端 `ResourceService.subgroupMatches` 保持一致。演示模式在这里必须同源——
 * 用户说「喵萌」时，演示里筛出 0 条、真后端却能筛到「喵萌奶茶屋」，
 * 看演示的人只会以为功能坏了。
 */
export function subgroupMatches(filter: string, itemSubgroup?: string | null): boolean {
  if (!filter) return true
  if (!itemSubgroup) return false
  const wanted = normalizeSubgroupName(filter)
  const actual = normalizeSubgroupName(itemSubgroup)
  if (wanted === actual) return true
  return (
    (wanted.length >= 2 && actual.includes(wanted)) ||
    (actual.length >= 2 && wanted.includes(actual))
  )
}

/** 比对前统一去掉所有空白并转小写，与后端 normalizeSubgroupName 一致 */
function normalizeSubgroupName(value: string): string {
  return value.replace(/\s+/g, '').toLowerCase()
}

export function demoFiles(task: DownloadTask) {
  // 合集（标题里带 [01-23] 这种区间）在现实里就是一堆单集文件。
  // 如果只生成一个文件，归类成功后会显示「已登记 1 集到《无职转生》」——
  // 拿一个明显不对的数字去演示一个正确的功能，看的人只会怀疑功能算错了。
  //
  // 注意区间括号里往往还跟着别的东西，写成 [01-23合集] 是字幕组的常见写法。
  // 只认「数字-数字]」会漏掉这种，于是这个展开一直没生效，页面照旧显示「已登记 1 集」。
  const rangePattern = /\[(\d{1,3})\s*[-~]\s*(\d{1,3})[^\]]*\]/
  const range = rangePattern.exec(task.name)
  if (range) {
    const from = Number(range[1])
    const to = Math.min(Number(range[2]), from + 30)
    const count = to - from + 1
    const each = Math.round((task.sizeBytes ?? 0) / count)
    const base = task.name.replace(rangePattern, '').replace(/\s+/g, ' ').trim()
    return Array.from({ length: count }, (_, i) => ({
      index: i,
      name: `${base} [${String(from + i).padStart(2, '0')}].mp4`,
      size: each,
      progress: task.progress,
      priority: 1,
    }))
  }
  return [
    {
      index: 0,
      name: `${task.name}.mkv`,
      size: task.sizeBytes ?? 0,
      progress: task.progress,
      priority: 1,
    },
  ]
}
