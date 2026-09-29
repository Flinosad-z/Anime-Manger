/**
 * 海报兜底：当封面缺失或加载失败时，用「排版式封面」代替破图。
 * 配色从与主题同源的 6 组深色渐变中按标题哈希稳定选取，
 * 同一部番每次渲染都得到同一张封面。
 */

export interface PosterTheme {
  from: string
  to: string
  ink: string
}

export const POSTER_THEMES: PosterTheme[] = [
  { from: '#2A1020', to: '#0B0D12', ink: '#F43F6E' },
  { from: '#0E2A28', to: '#0B0D12', ink: '#2DD4BF' },
  { from: '#2A2210', to: '#0B0D12', ink: '#F5B841' },
  { from: '#181030', to: '#0B0D12', ink: '#8B7BF7' },
  { from: '#2A1414', to: '#0B0D12', ink: '#EF6A5A' },
  { from: '#101E2E', to: '#0B0D12', ink: '#5B9DF9' },
]

function hash(input: string): number {
  let h = 2166136261
  for (let i = 0; i < input.length; i += 1) {
    h ^= input.charCodeAt(i)
    h = Math.imul(h, 16777619)
  }
  return Math.abs(h)
}

export function posterTheme(seed: string): PosterTheme {
  return POSTER_THEMES[hash(seed) % POSTER_THEMES.length]
}

/** 取标题里第一个「有分量」的字符作为封面主字母 */
export function posterInitial(title: string): string {
  const cleaned = title.replace(/^[\[【(（\s]+/, '').trim()
  const match = cleaned.match(/[一-龥぀-ヿA-Za-z0-9]/)
  return (match?.[0] ?? '番').toUpperCase()
}

/** 供内联 style 使用的渐变背景 */
export function posterStyle(seed: string): Record<string, string> {
  const theme = posterTheme(seed)
  return {
    backgroundImage: `radial-gradient(120% 90% at 22% 8%, ${theme.from} 0%, ${theme.to} 68%)`,
    '--poster-ink': theme.ink,
  }
}
