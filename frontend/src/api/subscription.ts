import { del, get, post, put } from './request'
import type { Subscription, SubscriptionPayload } from './types'

/* 订阅追番 — 规格 4.6 */

export const subscriptionApi = {
  list() {
    return get<Subscription[]>('/subscriptions')
  },

  create(payload: SubscriptionPayload) {
    return post<Subscription>('/subscriptions', payload)
  },

  update(id: number, payload: Partial<SubscriptionPayload>) {
    return put<Subscription>(`/subscriptions/${id}`, payload)
  },

  remove(id: number) {
    return del<boolean>(`/subscriptions/${id}`)
  },

  check(id: number) {
    return post<{ found: number; submitted: number; message: string }>(`/subscriptions/${id}/check`)
  },
}
