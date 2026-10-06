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

  /**
   * 删除任务。
   *
   * 后端会回查 qBittorrent 确认任务真的没了才返回成功 —— qBittorrent 碰到不认识的
   * hash 是直接忽略并返回 200 的，光看状态码分不出「删掉了」和「它压根没动」。
   * 所以这个调用**失败就是真的没删掉**，本地记录会被保留，可以重试。
   */
  remove(hash: string, deleteFiles = false) {
    return del<boolean>(`/downloads/${hash}`, { deleteFiles })
  },

  /**
   * 只清掉本地记录，完全不碰 qBittorrent。
   *
   * 给「qBittorrent 已经不可用」留的出口：删除现在会回查确认，确认不了就如实报失败，
   * 那样才诚实，但代价是连不上时这些任务会一直挂在页面上，总得有一条明确的路清掉它们。
   * 与「删除」分开成一个接口而不是加个参数，就是为了防止前端在删除失败时顺手退化成调它 ——
   * 那样用户根本不会察觉自己其实跳过了 qBittorrent。
   */
  forget(hash: string) {
    return post<boolean>(`/downloads/${hash}/forget`)
  },
}
