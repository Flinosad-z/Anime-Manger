import type { Anime, AnimeStatus } from './types'
import { demoState, episodesOf, fail, ok, paginate, parseBody } from './demoStore'
import { collectEpisodes, stats, withCounts, type DemoRoute } from './demoHelpers'

/* ---------------- 番剧库与剧集 ---------------- */

export const libraryRoutes: DemoRoute[] = [
  ['GET', /^\/animes\/stats$/, () => ok(stats())],
  [
    'GET',
    /^\/animes$/,
    ({ query }) => {
      const keyword = String(query.keyword ?? '').trim().toLowerCase()
      const status = String(query.status ?? '')
      const list = demoState.animes
        .filter((a) => {
          const hitKeyword =
            !keyword ||
            a.title.toLowerCase().includes(keyword) ||
            (a.originalTitle ?? '').toLowerCase().includes(keyword)
          const hitStatus = !status || a.status === status
          return hitKeyword && hitStatus
        })
        .map((a) => withCounts(a))
      return ok(paginate(list, Number(query.page), Number(query.size)))
    },
  ],
  [
    'GET',
    /^\/animes\/(\d+)$/,
    ({ params }) => {
      const id = Number(params[0])
      const anime = demoState.animes.find((a) => a.id === id)
      if (!anime) return fail('未找到该番剧', 404)
      return ok({ ...withCounts(anime), episodes: episodesOf(id) })
    },
  ],
  [
    'POST',
    /^\/animes$/,
    ({ body }) => {
      const payload = parseBody<Partial<Anime>>(body)
      const anime: Anime = {
        id: demoState.nextAnimeId++,
        title: payload.title ?? '未命名番剧',
        originalTitle: payload.originalTitle ?? null,
        coverUrl: payload.coverUrl ?? null,
        summary: payload.summary ?? null,
        totalEpisodes: payload.totalEpisodes ?? 0,
        airDate: payload.airDate ?? null,
        airWeekday: payload.airWeekday ?? null,
        status: (payload.status as AnimeStatus) ?? 'PLANNED',
        rating: payload.rating ?? null,
        tags: payload.tags ?? null,
        episodeCount: 0,
        watchedCount: 0,
        createdAt: new Date().toISOString(),
      }
      demoState.animes.unshift(anime)
      return ok(anime)
    },
  ],
  [
    'PUT',
    /^\/animes\/(\d+)$/,
    ({ params, body }) => {
      const anime = demoState.animes.find((a) => a.id === Number(params[0]))
      if (!anime) return fail('未找到该番剧', 404)
      Object.assign(anime, parseBody<Partial<Anime>>(body))
      return ok(anime)
    },
  ],
  [
    'DELETE',
    /^\/animes\/(\d+)$/,
    ({ params }) => {
      const id = Number(params[0])
      demoState.animes = demoState.animes.filter((a) => a.id !== id)
      return ok(true)
    },
  ],
  [
    'PATCH',
    /^\/animes\/(\d+)\/status$/,
    ({ params, body }) => {
      const anime = demoState.animes.find((a) => a.id === Number(params[0]))
      if (!anime) return fail('未找到该番剧', 404)
      anime.status = parseBody<{ status: AnimeStatus }>(body).status ?? anime.status
      return ok(anime)
    },
  ],

  /* ---------------- 剧集 ---------------- */
  ['GET', /^\/animes\/(\d+)\/episodes$/, ({ params }) => ok(episodesOf(Number(params[0])))],
  [
    'PATCH',
    /^\/episodes\/(\d+)\/watched$/,
    ({ params, body }) => {
      const id = Number(params[0])
      const watched = parseBody<{ watched: boolean }>(body).watched
      for (const list of collectEpisodes()) {
        const ep = list.find((e) => e.id === id)
        if (ep) {
          ep.watched = watched
          if (watched) ep.progressSeconds = ep.durationSeconds ?? 1440
          return ok(ep)
        }
      }
      return fail('未找到该剧集', 404)
    },
  ],
]
