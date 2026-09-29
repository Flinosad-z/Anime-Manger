import { ref } from 'vue'
import { animeApi, describeError, playApi } from '@/api'
import type { Anime, Episode } from '@/api/types'
import { useUiStore } from '@/stores/ui'
import { formatEpisode } from '@/utils/format'

/**
 * 选集播放的统一入口。
 * 首页卡片、详情页集数格、AI 助手都走这里，保证提示口径一致。
 */
export function usePlayback() {
  const ui = useUiStore()
  const pending = ref<number | null>(null)

  async function playEpisode(episode: Episode, animeTitle?: string): Promise<boolean> {
    if (episode.status !== 'READY') {
      ui.toast.warn('这一集还不能播放', `当前状态：${statusHint(episode.status)}`)
      return false
    }
    pending.value = episode.id
    try {
      const result = await playApi.playEpisode(episode.id)
      const label = `${animeTitle ? `${animeTitle} · ` : ''}第 ${formatEpisode(episode.episodeNo)} 话`
      if (episode.progressSeconds > 0 && episode.progressSeconds < (episode.durationSeconds ?? 0)) {
        ui.toast.success(`已从上次位置继续播放`, `${label} · 起点 ${Math.floor(episode.progressSeconds / 60)} 分`)
      } else {
        ui.toast.success(result.message || '已启动播放', label)
      }
      return true
    } catch (error) {
      ui.toast.error('播放失败', describeError(error))
      return false
    } finally {
      pending.value = null
    }
  }

  /** 直接播放某部番剧的「下一集」 */
  async function playAnime(anime: Anime): Promise<boolean> {
    pending.value = anime.id
    try {
      let episodes: Episode[] = []
      try {
        episodes = await animeApi.episodes(anime.id)
      } catch (error) {
        ui.toast.error('读取剧集失败', describeError(error))
        return false
      }

      const ready = episodes.filter((e) => e.status === 'READY')
      if (!ready.length) {
        ui.toast.warn('这部番还没有可播放的剧集', '先去「发现资源」找一集下下来')
        return false
      }

      const resume = ready.find(
        (e) => !e.watched && e.progressSeconds > 0 && e.progressSeconds < (e.durationSeconds ?? 0),
      )
      const next = resume ?? ready.find((e) => !e.watched) ?? ready[ready.length - 1]
      return await playEpisode(next, anime.title)
    } finally {
      pending.value = null
    }
  }

  return { pending, playEpisode, playAnime }
}

function statusHint(status: Episode['status']): string {
  switch (status) {
    case 'MISSING':
      return '尚未下载'
    case 'DOWNLOADING':
      return '下载中'
    case 'ERROR':
      return '文件异常'
    default:
      return status
  }
}
