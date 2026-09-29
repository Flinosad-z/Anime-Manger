import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { downloadApi, describeError } from '@/api'
import type { DownloadTask } from '@/api/types'
import { downloadCompleted } from '@/utils/status'

const POLL_INTERVAL = 3000

export const useDownloadStore = defineStore('downloads', () => {
  const tasks = ref<DownloadTask[]>([])
  const loading = ref(false)
  const error = ref('')
  const lastUpdated = ref<number>(0)

  let timer: number | null = null
  let subscribers = 0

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

  /** 进入下载页 / 应用启动时开启轮询；引用计数保证多个订阅者只跑一个定时器 */
  function startPolling(): void {
    subscribers += 1
    if (timer !== null) return
    void refresh(true)
    timer = window.setInterval(() => {
      if (document.hidden) return
      void refresh(true)
    }, POLL_INTERVAL)
  }

  function stopPolling(): void {
    subscribers = Math.max(0, subscribers - 1)
    if (subscribers === 0 && timer !== null) {
      window.clearInterval(timer)
      timer = null
    }
  }

  async function remove(hash: string, deleteFiles: boolean): Promise<void> {
    await downloadApi.remove(hash, deleteFiles)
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
    sync,
    classify,
  }
})
