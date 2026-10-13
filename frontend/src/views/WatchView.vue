<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { playApi } from '@/api'
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import { useLibraryStore } from '@/stores/library'
import { useUiStore } from '@/stores/ui'
import { usePlayback } from '@/composables/usePlayback'
import { EPISODE_STATUS_TEXT, formatEpisode } from '@/utils/format'
import { describeMediaError, streamUrl } from '@/utils/playback'
import type { Episode } from '@/api/types'

/**
 * 浏览器播放页，对应规格 7.4 的 /watch/:animeId/:episodeId。
 *
 * 番剧 ID 也放进路由，是因为这个页面要显示番剧名、还要能刷新后独立取到数据：
 * 只带 episodeId 就得为它单开一个「查一集」的接口，而按 animeId 取详情是现成的。
 *
 * 控件一律用浏览器自带的 controls（播放/暂停、进度、音量、倍速、全屏、空格与方向键都由它提供），
 * 不自己重写一套 —— 自绘控件是另一个功能的规模，而且做不到比浏览器更好。
 */
const props = defineProps<{ animeId: string; episodeId: string }>()

const router = useRouter()
const library = useLibraryStore()
const ui = useUiStore()
const playback = usePlayback()

const videoRef = ref<HTMLVideoElement | null>(null)
const mediaError = ref('')

const animeId = computed(() => Number(props.animeId))
const episode = computed<Episode | null>(
  () => library.episodes.find((e) => e.id === Number(props.episodeId)) ?? null,
)
const anime = computed(() => library.detail)
const title = computed(() => anime.value?.title ?? '')
const label = computed(() =>
  episode.value ? `第 ${formatEpisode(episode.value.episodeNo)} 话` : '',
)

async function load() {
  const id = animeId.value
  if (!Number.isFinite(id)) return
  await library.fetchDetail(id)
}

onMounted(load)
watch(animeId, load)

/** 复制路由地址：播放页常常要发给别人或自己另开一个窗口接着看 */
async function copyLink() {
  try {
    await navigator.clipboard.writeText(window.location.href)
    ui.toast.success('已复制播放页地址')
  } catch {
    ui.toast.warn('复制失败', '浏览器没给剪贴板权限，手动复制地址栏吧')
  }
}

function backToDetail() {
  if (episode.value) void router.push({ name: 'anime-detail', params: { id: props.animeId } })
  else void router.push({ name: 'library' })
}

const asking = ref(false)

/**
 * 同一个路径（/watch/:animeId/:episodeId）在同番内换集时，Vue 会复用本组件：
 * props.episodeId 变了、:src 也换了，但 mediaError / asking 这两个 ref 不会自己归位，
 * READY 分支会把上一集的错误串挂到新一集下面 —— 直到（或永远等不到）新的 error 事件。
 * 所以在 episodeId 变化时把残留清掉。默认 flush 为 'pre'，回调跑在组件重渲染之前，
 * 渲染看到的就是清空后的值。
 *
 * lastSavedAt 也必须在这里归位（它同样是实例状态，换集时不会自己重置）：新一集若沿用
 * 上一集的位置，节流判据 `now.progress - lastSavedAt < SAVE_INTERVAL_SECONDS` 会先算出
 * 负数，结果是新一集播到超过上一集的位置之前一次都不写。声明在文件末尾不影响这里 ——
 * 这个 watcher 不带 immediate，回调要到组件渲染后才跑，那时变量早已初始化。
 */
watch(
  () => props.episodeId,
  () => {
    mediaError.value = ''
    asking.value = false
    lastSavedAt = 0
  },
)

/**
 * 浏览器打不开时，我们只知道「打不开」。
 *
 * MediaError.message 在 Chrome 里基本是空串：MKV 封装不被支持还是 HEVC 10bit 不被支持，
 * 浏览器不会说。所以这里只说到「格式或编码不被支持」并把 code 一并显示出来 ——
 * 本项目不产出比自己知道的更具体的结论（规格 4.5）。
 *
 * 失败之后弹窗问一句是否改用 PotPlayer，确认才走 —— 这条降级路径是用户点过确认的，
 * 不是自动跳转。
 */
async function onMediaError() {
  const code = videoRef.value?.error?.code ?? 0
  mediaError.value = `浏览器打不开这个文件（格式或编码不被支持）。code ${code}：${describeMediaError(code)}`
  if (asking.value || !episode.value) return
  asking.value = true
  try {
    const target = episode.value
    const ok = await ui.confirm({
      title: '浏览器打不开这个文件',
      message: `${target.playbackReason || '这一类文件浏览器多半放不了'}。改用 PotPlayer 打开吗？`,
      confirmText: '用 PotPlayer 打开',
      cancelText: '知道了',
    })
    if (ok) await playback.playWith(target, 'potplayer', title.value)
  } finally {
    asking.value = false
  }
}

/* ---------------- 续播与进度回写（规格 4.5） ---------------- */

/** 每 10 秒写一次：太密是白写，太疏一次意外关闭就丢得多 */
const SAVE_INTERVAL_SECONDS = 10
let lastSavedAt = 0

function currentProgress(): { progress: number; duration: number | null } | null {
  const video = videoRef.value
  if (!video || !Number.isFinite(video.currentTime)) return null
  const duration =
    Number.isFinite(video.duration) && video.duration > 0 ? video.duration : null
  return { progress: video.currentTime, duration }
}

/**
 * 写回进度。
 *
 * 演示模式与「浏览器打不开」时都不写：前者没有真实媒体，后者时间轴没动过。
 * 失败只提示不打断播放 —— 丢一次进度不值得让人正在看的一集停下来。
 */
async function saveProgress(force = false) {
  if (ui.demoActive || mediaError.value || !episode.value) return
  const now = currentProgress()
  if (!now || now.progress <= 0) return
  if (!force && now.progress - lastSavedAt < SAVE_INTERVAL_SECONDS) return
  lastSavedAt = now.progress
  try {
    await playApi.saveProgress(episode.value.id, now.progress, now.duration ?? undefined)
  } catch {
    /* 静默：进度是尽力而为的记录，不是这一集能不能看的前提 */
  }
}

/**
 * 从上次的位置接着看。
 * 只在「有进度、且没看完」时跳 —— 看完的集从头播，否则用户重看时会莫名其妙从中间开始，
 * 这与后端 PotPlayer 那条路带 /seek 的判据是同一个方向。
 */
function onLoadedMetadata() {
  const video = videoRef.value
  const ep = episode.value
  if (!video || !ep) return
  const target = ep.progressSeconds
  const duration = Number.isFinite(video.duration) ? video.duration : 0
  if (target > 5 && !ep.watched && (duration <= 0 || target < duration * 0.95)) {
    video.currentTime = target
    ui.toast.info('已从上次位置继续播放', `起点 ${Math.floor(target / 60)} 分`)
  }
}

function onTimeUpdate() {
  void saveProgress(false)
}

function onPause() {
  void saveProgress(true)
}

/** 切走标签页时浏览器不保证给 unload，但一定会给 visibilitychange */
function onVisibilityChange() {
  if (document.visibilityState === 'hidden') void saveProgress(true)
}

onMounted(() => document.addEventListener('visibilitychange', onVisibilityChange))
onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', onVisibilityChange)
  void saveProgress(true)
})
</script>

<template>
  <div class="page watch-page">
    <div v-if="library.detailLoading && !episode" class="watch-skeleton">
      <SkeletonBlock height="34px" width="240px" />
      <SkeletonBlock height="56vh" />
    </div>

    <EmptyState
      v-else-if="!episode"
      title="没找到这一集"
      :description="library.detailError || '它可能已经从番剧库里被移除了。'"
    >
      <button class="btn btn-primary" type="button" @click="load">
        <AppIcon name="refresh" :size="15" />
        重新加载
      </button>
      <button class="btn" type="button" @click="router.push({ name: 'library' })">返回番剧库</button>
    </EmptyState>

    <template v-else>
      <header class="watch-head">
        <button class="btn btn-icon" type="button" title="返回详情页" @click="backToDetail">
          <AppIcon name="arrow-left" :size="16" />
        </button>
        <div class="watch-title">
          <h1 class="watch-anime">{{ title || '未知番剧' }}</h1>
          <span class="watch-episode num">{{ label }}</span>
        </div>
        <button class="btn btn-icon" type="button" title="复制播放页地址" @click="copyLink">
          <AppIcon name="copy" :size="16" />
        </button>
      </header>

      <div class="watch-stage">
        <!-- 演示模式：没有真实媒体文件，所以不设 src，也就没有假的片长与进度 -->
        <div v-if="ui.demoActive" class="watch-demo">
          <video class="watch-video" controls preload="none" />
          <p class="watch-note">演示模式：没有真实媒体文件</p>
        </div>

        <template v-else-if="episode.status === 'READY'">
          <video
            ref="videoRef"
            class="watch-video"
            controls
            preload="metadata"
            :src="streamUrl(episode.id)"
            @error="onMediaError"
            @loadedmetadata="onLoadedMetadata"
            @timeupdate="onTimeUpdate"
            @pause="onPause"
          />
          <p v-if="mediaError" class="watch-error">{{ mediaError }}</p>
        </template>

        <EmptyState
          v-else
          title="这一集还不能播放"
          :description="`当前状态：${EPISODE_STATUS_TEXT[episode.status] ?? episode.status}`"
        >
          <button class="btn" type="button" @click="backToDetail">回到详情页</button>
        </EmptyState>
      </div>
    </template>
  </div>
</template>

<style scoped>
.watch-page {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.watch-head {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
}

.watch-title {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: baseline;
  gap: var(--sp-3);
}

.watch-anime {
  font-family: var(--font-display);
  font-size: var(--fs-xl);
  font-weight: 600;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.watch-episode {
  color: var(--text-muted);
  font-size: var(--fs-md);
}

/* 黑底舞台：视频本身多半有黑边，给一个深色底不会让人觉得是加载失败 */
.watch-stage {
  position: relative;
  background: #000;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  overflow: hidden;
}

.watch-video {
  display: block;
  width: 100%;
  max-height: 78vh;
  background: #000;
}

.watch-demo .watch-video {
  /* 没有 src 时 <video> 高度会塌成 0，给一个舞台高度让控件看得见 */
  height: 46vh;
}

.watch-note,
.watch-error {
  padding: var(--sp-4) var(--sp-5);
  font-size: var(--fs-md);
  color: var(--text-secondary);
  border-top: 1px solid var(--border);
}

.watch-error {
  color: var(--danger);
}

.watch-skeleton {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}
</style>
