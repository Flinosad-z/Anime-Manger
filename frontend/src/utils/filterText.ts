import type { AiFilterResult, ResourceSort } from '@/api/types'

const RESOLUTION_PATTERNS: Array<[RegExp, string]> = [
  [/2160|4k|uhd/i, '2160p'],
  [/1440|2k/i, '1440p'],
  [/1080|fhd/i, '1080p'],
  [/720/i, '720p'],
]

const LANGUAGE_PATTERNS: Array<[RegExp, string]> = [
  [/简繁日|简日繁/, '简繁日'],
  [/简繁/, '简繁'],
  [/简日/, '简日'],
  [/简体|简中|chs/i, '简体'],
  [/繁体|繁中|cht/i, '繁体'],
  [/日语|生肉|raw/i, '日语'],
]

const SORT_PATTERNS: Array<[RegExp, ResourceSort]> = [
  [/体积|最大|清晰|画质|大文件/, 'size'],
  [/最新|最近|新出|刚出/, 'date'],
  [/做种|种子多|速度|快/, 'seeders'],
]

/**
 * 本地兜底解析：当 /api/ai/filter 不可用（后端未就绪或模型超时）时，
 * 用关键词规则把一句话拆成筛选条件，保证 AI 筛选面板始终可用。
 */
export function parseFilterTextLocally(text: string, knownSubgroups: string[] = []): AiFilterResult {
  const resolution = pick(RESOLUTION_PATTERNS, text)
  const language = pick(LANGUAGE_PATTERNS, text)
  const sort = pick(SORT_PATTERNS, text)
  const subgroup = knownSubgroups.find((name) => name && text.includes(name)) ?? ''

  const matched = [resolution, language, sort, subgroup].filter(Boolean)
  return {
    resolution,
    language,
    sort,
    subgroup,
    explain: matched.length
      ? `已从这句话里识别出 ${matched.length} 个条件：${matched.join('、')}`
      : '没能从这句话里识别出明确条件，先用关键词搜索',
  }
}

function pick<T>(patterns: Array<[RegExp, T]>, text: string): T | undefined {
  for (const [pattern, value] of patterns) {
    if (pattern.test(text)) return value
  }
  return undefined
}

/** 把筛选条件说成一句人话，用于面板回显 */
export function describeFilters(filters: {
  resolution?: string
  language?: string
  subgroup?: string
  sort?: string
}): string[] {
  const parts: string[] = []
  if (filters.resolution) parts.push(filters.resolution)
  if (filters.language) parts.push(`${filters.language}字幕`)
  if (filters.subgroup) parts.push(filters.subgroup)
  if (filters.sort) {
    const map: Record<string, string> = { size: '按体积', date: '按时间', seeders: '按做种数' }
    parts.push(map[filters.sort] ?? filters.sort)
  }
  return parts
}
