import { del, get } from './request'
import type { ChatMessage } from './types'

/* AI 助手历史 — 规格 4.7 */

export interface RawHistoryMessage {
  role: 'user' | 'assistant'
  content: string
  createdAt?: string
}

export const aiApi = {
  /** 历史消息由调用方做格式转换，这里只保证拿到原始数组 */
  async history(conversationId: string): Promise<RawHistoryMessage[]> {
    const data = await get<RawHistoryMessage[] | { list?: RawHistoryMessage[] }>(
      `/ai/history/${conversationId}`,
    )
    if (Array.isArray(data)) return data
    return data?.list ?? []
  },

  clear(conversationId: string) {
    return del<boolean>(`/ai/history/${conversationId}`)
  },
}

/** 把后端历史转成界面用的消息结构 */
export function toChatMessages(raw: RawHistoryMessage[]): ChatMessage[] {
  return raw.map((item, index) => ({
    id: `history-${index}`,
    role: item.role,
    content: item.content,
    createdAt: item.createdAt ? Date.parse(item.createdAt) || Date.now() : Date.now(),
  }))
}
