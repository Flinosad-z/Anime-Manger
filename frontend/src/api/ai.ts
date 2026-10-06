import { del, get, post } from './request'
import type { ChatMessage, ConfirmResult } from './types'

/* AI 助手历史与确认 — 规格 4.7 */

export interface RawHistoryMessage {
  role: 'user' | 'assistant'
  content: string
  createdAt?: string
}

export interface RawPendingConfirm {
  id: string
  action: string
  summary: string
  /** 毫秒时间戳（后端是 Long）；前端不做转换，直接拿来显示或判断过期 */
  expiresAt?: number | null
}

export interface RawHistory {
  messages: RawHistoryMessage[]
  pendingConfirms: RawPendingConfirm[]
}

export const aiApi = {
  /** 历史消息 + 还没过期的待确认动作（刷新页面后靠后者把卡片补回来） */
  async history(conversationId: string): Promise<RawHistory> {
    const data = await get<RawHistory | RawHistoryMessage[]>(`/ai/history/${conversationId}`)
    // 兼容只有消息数组的旧形状，避免后端没更新时整个历史都报错
    if (Array.isArray(data)) return { messages: data, pendingConfirms: [] }
    return {
      messages: data?.messages ?? [],
      pendingConfirms: data?.pendingConfirms ?? [],
    }
  },

  clear(conversationId: string) {
    return del<boolean>(`/ai/history/${conversationId}`)
  },

  /**
   * 确认或取消一个待确认动作。只传 approve —— 删哪个任务由后端登记时定下来，
   * 前端传什么都不作数（规格 4.7 的三条硬规矩之一）。
   */
  confirm(id: string, approve: boolean) {
    return post<ConfirmResult>(`/ai/confirmations/${id}`, { approve })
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
