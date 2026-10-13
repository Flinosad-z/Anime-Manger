import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { animeApi, describeError, playApi } from '@/api'
import type { Anime, Episode, PlaybackMode } from '@/api/types'
import { useUiStore } from '@/stores/ui'
import { formatEpisode } from '@/utils/format'
import { playbackModeOf, watchRoute } from '@/utils/playback'

/**
 * 选集播放的统一入口。
 * 首页卡片、详情页集数格、以及播放页里「改用 PotPlayer」的降级都走这里，保证提示口径一致。
 * AI 助手的播放不走这里——它由后端工具直接拉起 PotPlayer（规格 4.7），前端只显示进度条。
 */
export function usePlayback() {
  const ui = useUiStore()
  const router = useRouter()
  const pending = ref<number | null>(null)

  /** 按这一集的默认方式播（规格 4.5：默认值由后端算，前端只读） */
  async function playEpisode(episode: Episode, animeTitle?: string): Promise<boolean> {
    return await playWith(episode, playbackModeOf(episode), animeTitle)
  }

  /** 显式指定方式：详情页的列表按钮、以及「浏览器打不开」的弹窗降级都走这里 */
  async function playWith(episode: Episode, mode: PlaybackMode, animeTitle?: string): Promise<boolean> {
    if (episode.status !== 'READY') {
      ui.toast.warn('这一集还不能播放', `当前状态：${statusHint(episode.status)}`)
      return false
    }
    const label = `${animeTitle ? `${animeTitle} · ` : ''}第 ${formatEpisode(episode.episodeNo)} 话`

    if (mode === 'browser') {
      // 浏览器播放不经过后端：跳到播放页，出流由 <video> 自己按 Range 拉。
      // 所以这里既没有 pending、也没有成功 toast —— 播放页自己会显示发生了什么，
      // 在这里先报一句「已开始播放」是替浏览器下结论。
      await router.push(watchRoute(episode.animeId, episode.id))
      return true
    }

    pending.value = episode.id
    try {
      const result = await playApi.playEpisode(episode.id)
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

  return { pending, playEpisode, playWith, playAnime }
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
