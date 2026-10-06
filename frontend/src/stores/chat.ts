import { defineStore } from 'pinia'
import { computed, reactive, ref } from 'vue'
import { aiApi, describeError, streamSSE, toChatMessages } from '@/api'
import type { AiStreamEvent, ChatMessage, PendingConfirm, ToolStep } from '@/api/types'
import { useDownloadStore } from './downloads'

/** 工具名 → 界面文案（规格 4.7 的 @Tool 清单） */
const TOOL_META: Record<string, { label: string; running: string; done: string }> = {
  searchResources: { label: '搜索资源', running: '正在搜索 mikan 资源', done: '已完成资源搜索' },
  downloadResource: { label: '提交下载', running: '正在提交到 qBittorrent', done: '已提交下载' },
  listLibrary: { label: '查询番剧库', running: '正在查询番剧库', done: '已读取番剧库' },
  playEpisode: { label: '拉起播放', running: '正在拉起 PotPlayer', done: '已启动播放' },
  getDownloadStatus: { label: '读取下载进度', running: '正在读取下载进度', done: '已读取下载进度' },
  listUnclassifiedDownloads: {
    label: '查找未归类',
    running: '正在查找未归类的合集',
    done: '已找到未归类的合集',
  },
  createAnime: { label: '新建番剧', running: '正在新建番剧', done: '已新建番剧' },
  classifyDownload: { label: '归类', running: '正在归类并入库', done: '已归类' },
  syncDownload: { label: '同步入库', running: '正在同步入库', done: '已同步入库' },
  deleteDownload: { label: '删除下载', running: '正在准备删除', done: '已提交删除确认' },
}

function metaOf(name: string) {
  return TOOL_META[name] ?? { label: name, running: `正在执行 ${name}`, done: `${name} 已完成` }
}

function newId(prefix: string): string {
  return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`
}

function conversationId(): string {
  try {
    const key = 'smart-anime:conversation-id'
    const existing = localStorage.getItem(key)
    if (existing) return existing
    const created =
      typeof crypto !== 'undefined' && 'randomUUID' in crypto
        ? crypto.randomUUID()
        : `conv-${Date.now().toString(36)}`
    localStorage.setItem(key, created)
    return created
  } catch {
    return 'local-conversation'
  }
}

export const useChatStore = defineStore('chat', () => {
  const messages = ref<ChatMessage[]>([])
  const streaming = ref(false)
  const historyLoading = ref(false)
  const error = ref('')
  const conversation = ref(conversationId())

  let controller: AbortController | null = null

  const isEmpty = computed(() => messages.value.length === 0)

  async function loadHistory() {
    historyLoading.value = true
    try {
      const raw = await aiApi.history(conversation.value)
      messages.value = toChatMessages(raw.messages)
      // 卡片活在内存里，刷新一次就没了，而后端那条动作还活着。
      // 挂到最后一条助手消息上 —— 那正是说「界面上有张卡片」的那条。
      const last = [...messages.value].reverse().find((m) => m.role === 'assistant')
      if (last && raw.pendingConfirms.length) {
        last.confirms = raw.pendingConfirms.map((c) => ({
          id: c.id,
          action: c.action,
          summary: c.summary,
          expiresAt: c.expiresAt,
          status: 'pending' as const,
        }))
      }
      error.value = ''
    } catch (err) {
      // 历史接口失败不阻塞对话，只是没有开场白
      error.value = describeError(err)
    } finally {
      historyLoading.value = false
    }
  }

  async function clear() {
    abort()
    try {
      await aiApi.clear(conversation.value)
    } catch {
      /* 清空失败也把本地清掉，避免界面卡住 */
    }
    messages.value = []
    error.value = ''
  }

  function abort() {
    controller?.abort()
    controller = null
    streaming.value = false
    const last = messages.value[messages.value.length - 1]
    if (last?.streaming) {
      last.streaming = false
      if (!last.content) last.content = '（已停止生成）'
    }
  }

  function applyEvent(message: ChatMessage, event: AiStreamEvent) {
    if (event.type === 'text') {
      message.content += event.content
      return
    }
    if (event.type === 'error') {
      message.error = true
      message.content += `\n\n出错：${event.message}`
      return
    }
    if (event.type === 'confirm') {
      const confirms = message.confirms ?? (message.confirms = [])
      // 后端同一轮只会推一次，但重连/重放时别摆两张一样的卡片
      if (!confirms.some((c) => c.id === event.id)) {
        confirms.push({
          id: event.id,
          action: event.action,
          summary: event.summary,
          status: 'pending',
        })
      }
      return
    }
    if (event.type !== 'tool') return

    const steps = message.steps ?? (message.steps = [])
    const running = [...steps].reverse().find((s) => s.name === event.name && s.status === 'running')

    // 后端可能分两次推送同一工具：先 args，后 result
    if (running && event.result === undefined) {
      running.args = event.args ?? running.args
      return
    }
    if (running && event.result !== undefined) {
      running.status = 'done'
      // 文案也要跟着翻。界面（ToolStepList）同时画 step.label 和一个状态角标，
      // 只改 status 的话会变成「正在搜索 mikan 资源」配一个「✓ 完成」，自相矛盾。
      running.label = metaOf(event.name).done
      running.result = event.result
      return
    }

    const meta = metaOf(event.name)
    const step: ToolStep = {
      id: newId('step'),
      name: event.name,
      label: event.result !== undefined ? meta.done : meta.running,
      args: event.args,
      status: event.result !== undefined ? 'done' : 'running',
      result: event.result,
    }
    steps.push(step)
  }

  async function send(text: string) {
    const content = text.trim()
    if (!content || streaming.value) return

    error.value = ''
    messages.value.push({
      id: newId('user'),
      role: 'user',
      content,
      createdAt: Date.now(),
    })

    // 必须是 reactive 的，不能是裸对象。
    //
    // messages 是 ref([])，push 进去的东西如果是裸对象，而调用方还留着这个引用直接改它
    // （下面 applyEvent 干的正是这件事），那改动就绕过了代理的 set 拦截器 —— Vue 一次
    // 更新通知都收不到。表现是：数据和工具步骤全都正确地进了 store，界面上却一直空白，
    // 直到整页刷新 —— 因为 loadHistory 是 `messages.value = [...]` 整个数组替换，
    // 会重新挂载，看起来「刷新一下就好了」。
    //
    // 包成 reactive 之后，content 的增量、steps 以及每个步骤的 status/label 才真正接上渲染。
    const reply = reactive<ChatMessage>({
      id: newId('assistant'),
      role: 'assistant',
      content: '',
      steps: [],
      createdAt: Date.now(),
      streaming: true,
    })
    messages.value.push(reply)
    streaming.value = true
    controller = new AbortController()

    try {
      await streamSSE(
        '/ai/chat',
        { conversationId: conversation.value, message: content },
        (payload) => applyEvent(reply, payload as AiStreamEvent),
        controller.signal,
      )
    } catch (err) {
      reply.error = true
      reply.content =
        reply.content || `AI 助手暂时不可用：${describeError(err)}。请确认后端服务已启动。`
    } finally {
      reply.streaming = false
      streaming.value = false
      controller = null
      // 把仍在转的步骤标记为结束，避免界面停在「进行中」
      reply.steps?.forEach((s) => {
        if (s.status === 'running') {
          s.status = 'done'
          s.label = metaOf(s.name).done
        }
      })
    }
  }

  function confirmTarget(id: string): PendingConfirm | undefined {
    for (const message of messages.value) {
      const found = message.confirms?.find((c) => c.id === id)
      if (found) return found
    }
    return undefined
  }

  /**
   * 用户点了确认卡片上的按钮。
   *
   * 执行在后端，前端只负责显示结果 —— 包括「已经失效了」这种失败：
   * 那说明这条动作超时或已经处理过，如实显示比假装成功安全得多。
   */
  async function confirmPending(id: string, approve: boolean) {
    const target = confirmTarget(id)
    if (!target || target.status !== 'pending') return
    target.status = 'running'
    target.message = undefined
    try {
      const result = await aiApi.confirm(id, approve)
      target.status = approve ? 'done' : 'cancelled'
      target.message = result.message
      // 删除是后端工具调用干的，前端没有别的地方会知道。不刷这一次的话，
      // 用户回到下载页会看见那个任务还好端端摆着，以为根本没删掉。
      if (approve) await useDownloadStore().refresh(true)
    } catch (err) {
      target.status = 'failed'
      target.message = describeError(err)
    }
  }

  return {
    messages,
    streaming,
    historyLoading,
    error,
    conversation,
    isEmpty,
    loadHistory,
    clear,
    abort,
    send,
    confirmPending,
  }
})
