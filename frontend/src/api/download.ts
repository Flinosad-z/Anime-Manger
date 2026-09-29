import { del, get, post } from './request'
import type { DownloadTask, ImportResult } from './types'

/* 下载管理 — 规格 4.4 */

export const downloadApi = {
  list() {
    return get<DownloadTask[]>('/downloads')
  },

  detail(hash: string) {
    return get<DownloadTask>(`/downloads/${hash}`)
  },

  /** 同步入库。返回的是「这次登记了几集」而不是任务对象 —— 见 ImportResult 的说明 */
  sync(hash: string) {
    return post<ImportResult>(`/downloads/${hash}/sync`)
  },

  /** 归类：把任务归到某部番剧下，并立刻尝试入库 */
  classify(hash: string, animeId: number) {
    return post<ImportResult>(`/downloads/${hash}/classify`, { animeId })
  },

  remove(hash: string, deleteFiles = false) {
    return del<boolean>(`/downloads/${hash}`, { deleteFiles })
  },
}
