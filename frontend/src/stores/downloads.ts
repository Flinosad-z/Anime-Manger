import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { downloadApi, describeError } from '@/api'
import type { DownloadTask } from '@/api/types'
import { downloadCompleted } from '@/utils/status'

const POLL_INTERVAL = 3000

export const useDownloadStore = defineStore('downloads', () => {
  const tasks = ref<DownloadTask[]>([])
  const loading = ref(false)
  const error = ref('')
  const lastUpdated = ref<number>(0)

  const active = computed(() =>
    tasks.value.filter(
      (t) => !downloadCompleted(t.state) && t.state !== 'pausedDL' && t.state !== 'error',
    ),
  )
  const finished = computed(() => tasks.value.filter((t) => downloadCompleted(t.state)))
  const paused = computed(() =>
    tasks.value.filter((t) => t.state === 'pausedDL' || t.state === 'pausedUP'),
  )

  /**
   * 下完了但还没归到任何番剧的任务 —— 这些在库里等于不存在：
   * 后端的入库流程要求先有番剧，没归属就一集都不会登记。
   * 只取已下完的，因为没下完的还来得及在提交弹窗或后续操作里处理，
   * 混在一起会让这个列表变成「所有还没归类的任务」，反而看不出该动手的是哪几条。
   */
  const unclassified = computed(() =>
    tasks.value.filter((t) => !t.animeId && downloadCompleted(t.state)),
  )

  const totalSpeed = computed(() =>
    tasks.value.reduce((sum, t) => sum + (t.downloadSpeed ?? 0), 0),
  )

  const overallProgress = computed(() => {
    const size = tasks.value.reduce((s, t) => s + (t.sizeBytes ?? 0), 0)
    if (!size) return 0
    const done = tasks.value.reduce((s, t) => s + (t.downloadedBytes ?? (t.sizeBytes ?? 0) * t.progress), 0)
    return Math.min(1, done / size)
  })

  /** 静默刷新，轮询用 */
  async function refresh(silent = true): Promise<void> {
    if (!silent) loading.value = true
    try {
      tasks.value = await downloadApi.list()
      error.value = ''
      lastUpdated.value = Date.now()
    } catch (err) {
      error.value = describeError(err)
    } finally {
      loading.value = false
    }
  }

  /* ------------------------------------------------------------------
     轮询：只在真的需要的时候才转
     ------------------------------------------------------------------
     这里原本是「应用一启动就开着一个 3 秒定时器，直到浏览器关掉」。于是不管你停在
     哪个页面，后端每分钟都会收到 20 次 GET /api/downloads —— 而那个接口要全表查一次
     download_task、再串行问一遍 qBittorrent。开着一整个下午就是几千次没人看的查询。

     现在它只在两种情况之一下转：
       · 有人正开着下载页（subscribers > 0）—— 你要看，就给你最新的；
       · 或者确实有任务在下载（active 非空）—— 侧栏角标要跟着动。
     两者都不成立时定时器被彻底清掉，一次请求都不发。
  */

  let timer: number | null = null
  let subscribers = 0

  function shouldPoll(): boolean {
    return subscribers > 0 || active.value.length > 0
  }

  function stopTimer(): void {
    if (timer !== null) {
      window.clearInterval(timer)
      timer = null
    }
  }

  /** 让定时器与 shouldPoll() 保持一致：该转就转，不该转就立刻停 */
  function syncTimer(): void {
    if (!shouldPoll()) {
      stopTimer()
      return
    }
    if (timer === null) {
      timer = window.setInterval(tick, POLL_INTERVAL)
    }
  }

  async function tick(): Promise<void> {
    // 标签页在后台时不动：看不见的进度没必要每 3 秒问一次
    if (document.hidden) return
    await refresh(true)
  }

  // 任务表一变就重新判断还需不需要转。最后一个任务下完的那一刻，
  // 定时器会在这里被清掉，而不是一直空转到用户把标签页关掉
  watch(() => active.value.length, syncTimer)

  /**
   * 订阅轮询。引用计数保证多个订阅者只跑一个定时器。
   * 注意 subscribe 不等于「一定在轮询」：没有任何任务在下载、订阅者又只有自己时，
   * 定时器照样是不转的 —— 要不要转由 syncTimer 按 shouldPoll 决定。
   */
  function startPolling(): void {
    subscribers += 1
    // 刚进来的人要看的是此刻的进度，不是 3 秒前的 —— 先立刻拉一次再说
    void refresh(true)
    syncTimer()
  }

  function stopPolling(): void {
    subscribers = Math.max(0, subscribers - 1)
    syncTimer()
  }

  /**
   * 删除任务。后端确认 qBittorrent 里真的删掉了才会成功返回，
   * 失败时抛错、本地记录保持不动 —— 所以这里不能吞异常，也不能提前把行从列表里抹掉。
   */
  async function remove(hash: string, deleteFiles: boolean): Promise<void> {
    await downloadApi.remove(hash, deleteFiles)
    tasks.value = tasks.value.filter((t) => t.torrentHash !== hash)
  }

  /** 只清本地记录：不碰 qBittorrent，也不动剧集状态 */
  async function forget(hash: string): Promise<void> {
    await downloadApi.forget(hash)
    tasks.value = tasks.value.filter((t) => t.torrentHash !== hash)
  }

  async function sync(hash: string) {
    const result = await downloadApi.sync(hash)
    await refresh(true)
    return result
  }

  /** 归类：把任务归到某部番剧下并立即尝试入库 */
  async function classify(hash: string, animeId: number) {
    const result = await downloadApi.classify(hash, animeId)
    await refresh(true)
    return result
  }

  return {
    tasks,
    loading,
    error,
    lastUpdated,
    active,
    finished,
    paused,
    unclassified,
    totalSpeed,
    overallProgress,
    refresh,
    startPolling,
    stopPolling,
    remove,
    forget,
    sync,
    classify,
  }
})
