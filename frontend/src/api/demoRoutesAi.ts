import type { DemoRoute } from './demoHelpers'
import { demoState, ok, parseBody } from './demoStore'

/* ---------------- AI 助手的破坏性动作确认 ---------------- */

export const aiRoutes: DemoRoute[] = [
  // 演示模式里这条动作的 id 直接用 torrentHash（真后端是随机 uuid），
  // 这样确认之后下载列表里真的会少一条 —— 不然演示会演一个「删了但还在」的假象。
  [
    'POST',
    /^\/ai\/confirmations\/(.+)$/,
    ({ params, body }) => {
      const { approve } = parseBody<{ approve: boolean }>(body)
      if (!approve) return ok({ success: true, message: '已取消，什么都没有改动。' })
      const hash = params[0]
      const before = demoState.downloads.length
      demoState.downloads = demoState.downloads.filter((d) => d.torrentHash !== hash)
      if (demoState.downloads.length === before) {
        return ok({ success: true, message: '（演示模式）这条任务已经不在列表里了。' })
      }
      return ok({ success: true, message: '已删除该下载任务，并删除了磁盘文件。' })
    },
  ],
]
