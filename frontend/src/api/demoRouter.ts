import { demoDelay, fail } from './demoStore'
import type { Ctx } from './demoHelpers'
import { libraryRoutes } from './demoRoutesLibrary'
import { resourceRoutes } from './demoRoutesResource'
import { systemRoutes } from './demoRoutesSystem'
import { aiRoutes } from './demoRoutesAi'

/* ============================================================
   演示请求路由：按 method + path 匹配，返回统一信封
   路由表按领域拆在 demoRoutes* 里，这里只做汇总与匹配
   ============================================================ */

export interface DemoRequest {
  method?: string
  url?: string
  params?: Record<string, unknown>
  data?: unknown
}

const routes = [...libraryRoutes, ...resourceRoutes, ...systemRoutes, ...aiRoutes]

export async function matchDemoRoute(req: DemoRequest): Promise<unknown> {
  await demoDelay(180)
  const method = (req.method ?? 'GET').toUpperCase()
  const path = (req.url ?? '').replace(/^\/api/, '').split('?')[0]
  const ctx: Ctx = { params: [], query: req.params ?? {}, body: req.data }

  for (const [m, pattern, handler] of routes) {
    if (m !== method) continue
    const match = pattern.exec(path)
    if (match) return handler({ ...ctx, params: match.slice(1) })
  }
  return fail(`演示模式未实现该接口：${method} ${path}`, 501)
}
