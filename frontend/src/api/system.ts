import { get } from './request'
import type { HealthItem, SystemConfig, SystemHealth } from './types'

/* 系统 — 规格 4.8 */

/**
 * 把响应规整成 { items }。
 *
 * 这里**刻意不再兼容各种猜测形状**。之前它会把任何对象都按
 * 「键 → 值」硬拆成健康项，于是后端一旦发 `{status, components}`，
 * 页面上就出现了名叫 `status` 和 `components` 的两张假卡片，
 * 真实的依赖一项都看不到，而且不报任何错。
 * 契约就是 `types.ts` 里的 SystemHealth，认不出就明确失败，
 * 让 DependencyHealth 的错误态把问题说出来。
 */
function normalizeHealth(payload: SystemHealth | HealthItem[] | null): SystemHealth {
  if (Array.isArray(payload)) {
    return { items: payload.map(normalizeItem) }
  }
  if (Array.isArray(payload?.items)) {
    return { checkedAt: payload.checkedAt, items: payload.items.map(normalizeItem) }
  }
  throw new Error('健康检查响应里没有 items 数组，无法识别其形状（见 docs/01-技术规格.md 4.8）')
}

/** 逐项归一：state 统一成大写枚举，缺失时标为 UNKNOWN 而不是猜成可用 */
function normalizeItem(item: HealthItem): HealthItem {
  return { ...item, state: toState(String(item?.state ?? 'UNKNOWN')) }
}

function toState(raw: string): HealthItem['state'] {
  const v = raw.toUpperCase()
  if (v === 'UP' || v === 'OK' || v === 'CONNECTED' || v === 'TRUE') return 'UP'
  if (v === 'DEGRADED' || v === 'WARN' || v === 'WARNING') return 'DEGRADED'
  if (v === 'DOWN' || v === 'FALSE' || v === 'ERROR') return 'DOWN'
  return 'UNKNOWN'
}

export const systemApi = {
  async health(): Promise<SystemHealth> {
    const data = await get<SystemHealth | HealthItem[]>('/system/health')
    return normalizeHealth(data)
  },

  config() {
    return get<SystemConfig>('/system/config')
  },
}
