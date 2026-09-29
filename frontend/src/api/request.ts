import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import type { ApiEnvelope } from './types'
import { activateAutoDemo, isDemoActive, isAutoActivated } from './demoStore'
import { matchDemoRoute } from './demoRouter'

/* ============================================================
   统一请求层
   - 统一 axios 实例（/api 前缀，由 vite 代理到 :8080）
   - 解包 { code, message, data }，code 非 0 抛 ApiError
   - 网络层错误归一化为可读中文提示
   - 后端不可达时可自动切到演示数据（仅一次，且界面会明示）
   ============================================================ */

export type ApiErrorKind = 'business' | 'network' | 'timeout' | 'server' | 'canceled'

export class ApiError extends Error {
  code: number
  kind: ApiErrorKind

  constructor(message: string, code = -1, kind: ApiErrorKind = 'business') {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.kind = kind
  }
}

export const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '/api',
  timeout: 25_000,
  headers: { 'Content-Type': 'application/json' },
})

/** 演示模式切换时的广播，UI 层据此显示提示条 */
type DemoListener = () => void
const demoListeners = new Set<DemoListener>()

export function onDemoFallback(fn: DemoListener): () => void {
  demoListeners.add(fn)
  return () => demoListeners.delete(fn)
}

function notifyDemo() {
  demoListeners.forEach((fn) => fn())
}

function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error
  const err = error as AxiosError
  if (err?.code === 'ERR_CANCELED') return new ApiError('请求已取消', -1, 'canceled')
  if (err?.code === 'ECONNABORTED') return new ApiError('请求超时，后端没有在预期时间内响应', -1, 'timeout')
  const status = err?.response?.status
  if (status) {
    const detail = extractMessage(err.response?.data)
    return new ApiError(detail || `服务返回 ${status}`, status, status >= 500 ? 'server' : 'business')
  }
  if (err?.request) return new ApiError('无法连接后端服务（默认 http://localhost:8080）', -1, 'network')
  return new ApiError(err?.message || '未知错误', -1, 'network')
}

function extractMessage(data: unknown): string {
  if (!data) return ''
  if (typeof data === 'string') return data.slice(0, 200)
  const obj = data as Record<string, unknown>
  return typeof obj.message === 'string' ? obj.message : ''
}

/** 未解包的原始请求：返回 { code, message, data } */
async function rawRequest<T>(config: AxiosRequestConfig): Promise<ApiEnvelope<T>> {
  if (isDemoActive()) {
    return (await matchDemoRoute({
      method: config.method,
      url: config.url,
      params: config.params,
      data: config.data,
    })) as ApiEnvelope<T>
  }

  try {
    const res = await http.request<ApiEnvelope<T>>(config)
    return res.data
  } catch (error) {
    const apiError = toApiError(error)
    // 仅在「完全连不上」且用户允许自动降级时，切到演示数据
    if (apiError.kind === 'network' && activateAutoDemo()) {
      notifyDemo()
      return (await matchDemoRoute({
        method: config.method,
        url: config.url,
        params: config.params,
        data: config.data,
      })) as ApiEnvelope<T>
    }
    throw apiError
  }
}

/** 业务请求：成功返回 data，失败抛 ApiError */
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const envelope = await rawRequest<T>(config)
  if (envelope.code !== 0) {
    throw new ApiError(envelope.message || '操作失败', envelope.code, 'business')
  }
  return envelope.data
}

export const get = <T>(url: string, params?: Record<string, unknown>) =>
  request<T>({ method: 'GET', url, params })

export const post = <T>(url: string, data?: unknown) => request<T>({ method: 'POST', url, data })

export const put = <T>(url: string, data?: unknown) => request<T>({ method: 'PUT', url, data })

export const patch = <T>(url: string, data?: unknown) => request<T>({ method: 'PATCH', url, data })

export const del = <T>(url: string, params?: Record<string, unknown>) =>
  request<T>({ method: 'DELETE', url, params })

export { isAutoActivated }

/** 把任意异常转成给用户看的一句话 */
export function describeError(error: unknown): string {
  if (error instanceof ApiError) return error.message
  if (error instanceof Error) return error.message
  return '发生了未知错误'
}

/**
 * SSE 流式请求（AI 对话）。
 * 用 fetch + ReadableStream 手工解析，避免额外依赖；
 * 后端返回形如 `data: {"type":"text","content":"…"}`
 */
export async function streamSSE(
  url: string,
  body: unknown,
  onEvent: (payload: unknown) => void,
  signal?: AbortSignal,
): Promise<void> {
  if (isDemoActive()) {
    await import('./demoStream').then((m) => m.runDemoStream(body, onEvent, signal))
    return
  }

  const base = import.meta.env.VITE_API_BASE || '/api'
  let response: Response
  try {
    response = await fetch(`${base}${url}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify(body),
      signal,
    })
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') return
    if (activateAutoDemo()) {
      notifyDemo()
      await import('./demoStream').then((m) => m.runDemoStream(body, onEvent, signal))
      return
    }
    throw new ApiError('无法连接后端服务，AI 助手暂时不可用', -1, 'network')
  }

  if (!response.ok || !response.body) {
    throw new ApiError(`AI 服务返回 ${response.status}`, response.status, 'server')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })

    // SSE 以空行分隔事件
    const chunks = buffer.split('\n\n')
    buffer = chunks.pop() ?? ''
    for (const chunk of chunks) {
      for (const line of chunk.split('\n')) {
        const trimmed = line.trim()
        if (!trimmed.startsWith('data:')) continue
        const payload = trimmed.slice(5).trim()
        if (!payload || payload === '[DONE]') continue
        try {
          onEvent(JSON.parse(payload))
        } catch {
          onEvent({ type: 'text', content: payload })
        }
      }
    }
  }
}
