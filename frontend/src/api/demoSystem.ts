import type { HealthItem } from './types'

/* ---------------- 演示的依赖健康状态 ---------------- */

/** 刻意包含一个 DEGRADED 和一个 DOWN，好让设置页的三种色调都能被看到 */
export function demoHealth(): HealthItem[] {
  return [
    { name: 'MySQL', key: 'mysql', state: 'UP', detail: 'smart_anime @ localhost:3306', latencyMs: 3 },
    { name: 'Redis', key: 'redis', state: 'UP', detail: 'db0 @ localhost:6379', latencyMs: 1 },
    { name: 'qBittorrent', key: 'qbittorrent', state: 'UP', detail: 'v4.6.2 WebUI', latencyMs: 22 },
    {
      name: 'PotPlayer',
      key: 'potplayer',
      state: 'UP',
      detail: 'C:\\Program Files\\DAUM\\PotPlayer\\PotPlayerMini64.exe',
      latencyMs: null,
    },
    { name: 'DeepSeek', key: 'deepseek', state: 'UP', detail: 'deepseek-flash', latencyMs: 380 },
    { name: 'mikan', key: 'mikan', state: 'DEGRADED', detail: '主域超时，已切备用域 mikanime.tv', latencyMs: 1420 },
    { name: 'Bangumi', key: 'bangumi', state: 'DOWN', detail: '连接超时（海外服务，未配置代理）', latencyMs: 8000 },
  ]
}
