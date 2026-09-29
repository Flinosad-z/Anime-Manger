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

/** 「XX字幕组」这种说法里，名字就在「字幕组」前面 */
const SUBGROUP_PATTERN = /([^\s，,。.；;、：:"'“”（）()【】[\]]{2,12})字幕[组社]/
/** 抓到的名字前面常挂着引导词，它们不是名字的一部分。长的写在前面 */
const SUBGROUP_LEAD_IN = /^(最好是|比较喜欢|想看|要看|首选|优先|首先|最好|喜欢|要|用|选|找|来|给)/

/**
 * 本地兜底解析：当 /api/ai/filter 不可用（后端未就绪或模型超时）时，
 * 用关键词规则把一句话拆成筛选条件，保证 AI 筛选面板始终可用。
 */
export function parseFilterTextLocally(text: string, knownSubgroups: string[] = []): AiFilterResult {
  const resolution = pick(RESOLUTION_PATTERNS, text)
  const language = pick(LANGUAGE_PATTERNS, text)
  const sort = pick(SORT_PATTERNS, text)
  const subgroup = pickSubgroup(text, knownSubgroups)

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

/**
 * 认字幕组。候选列表能比对就先比对——候选名出现在原文里是硬事实，不需要推断；
 * 比对不上再从原话本身认，「优先喵萌字幕组」里「字幕组」前面就是名字。
 *
 * 最后这一步是 2026-09-29 补的：以前直接 `?? ''`，一旦候选列表是空的
 * （关键词还没搜过、或者用户说的名字这个关键词下确实没人用），用户明确说出来的
 * 字幕组条件就被静默丢掉了，结果里混进别的字幕组而他完全看不出来。
 */
function pickSubgroup(text: string, knownSubgroups: string[]): string {
  const known = knownSubgroups.find((name) => name && text.includes(name))
  if (known) return known
  // 候选名没有整体出现，可能是简称（「喵萌」vs「喵萌奶茶屋」），退一步用候选名的前缀找
  for (const name of knownSubgroups) {
    for (let len = name.length - 1; len >= 2; len--) {
      if (text.includes(name.slice(0, len))) return name.slice(0, len)
    }
  }
  const matched = SUBGROUP_PATTERN.exec(text)
  if (matched) {
    const name = matched[1].replace(SUBGROUP_LEAD_IN, '').trim()
    if (name.length >= 2) return name
  }
  return ''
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
