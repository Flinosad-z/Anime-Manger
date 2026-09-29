import { get, post } from './request'
import type {
  AiFilterResult,
  DownloadSubmitPayload,
  DownloadSubmitResult,
  MagnetResult,
  PageResult,
  Resource,
  ResourceQuery,
  SubgroupStat,
} from './types'

/* 资源搜索 — 规格 4.3 */

export const resourceApi = {
  search(query: ResourceQuery) {
    return get<PageResult<Resource>>('/resources/search', {
      keyword: query.keyword,
      resolution: query.resolution || undefined,
      language: query.language || undefined,
      subgroup: query.subgroup || undefined,
      sort: query.sort || undefined,
      page: query.page ?? 1,
      size: query.size ?? 20,
    })
  },

  subgroups(keyword: string) {
    return get<SubgroupStat[]>('/resources/subgroups', { keyword })
  },

  magnet(infoHash: string) {
    return get<MagnetResult>(`/resources/${infoHash}/magnet`)
  },

  download(payload: DownloadSubmitPayload) {
    return post<DownloadSubmitResult>('/resources/download', payload)
  },
}

/** AI 筛选解析的附加上下文 */
export interface AiFilterContext {
  /** 当前搜索的番剧关键词，只作为上下文，不参与条件计算 */
  animeKeyword?: string
  /** 当前关键词下真实存在的字幕组，用于把「喵萌」这类简称归一到真实名称 */
  subgroups?: string[]
}

/**
 * AI 智能筛选：把一句话需求转成结构化筛选条件。
 *
 * 后端保证接口本身不会因模型出错而失败（会降级为规则解析），
 * 但网络不通或后端未启动时仍会抛错，调用方需要自己兜底。
 */
export const aiFilterApi = {
  parse(keyword: string, context: AiFilterContext = {}) {
    return post<AiFilterResult>('/ai/filter', {
      keyword,
      animeKeyword: context.animeKeyword || undefined,
      subgroups: context.subgroups?.length ? context.subgroups : undefined,
    })
  },
}
