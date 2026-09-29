import type { AiStreamEvent } from './types'
import { demoDelay, demoState } from './demoStore'

/* ============================================================
   演示模式下的 AI 流式应答
   按用户意图挑选一条脚本，逐字吐字 + 可视化工具调用步骤
   ============================================================ */

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

interface Script {
  tool?: { name: string; args: Record<string, unknown>; result: string }
  before: string
  after: string
}

function pickScript(message: string): Script {
  const m = message.toLowerCase()

  if (/下|下载|down/.test(m)) {
    return {
      before: '我先把这部番的资源搜一遍，再挑一个最合适的提交下载。',
      tool: {
        name: 'searchResources',
        args: { keyword: '葬送的芙莉莲', resolution: '1080p', language: '简体' },
        result: '命中 8 条资源，已按字幕组优先级排序',
      },
      after:
        '找到 8 条资源。喵萌奶茶屋的 1080p 简体版本体积最合理（503.9 MB），已经提交到 qBittorrent 开始下载，你可以在「下载管理」里看到实时进度。',
    }
  }

  if (/播放|看|play/.test(m)) {
    return {
      before: '查一下这一集的本地文件。',
      tool: {
        name: 'playEpisode',
        args: { animeId: 1, episodeNo: 12 },
        result: '已定位文件并拉起 PotPlayer，从 08:00 续播',
      },
      after: '已经让 PotPlayer 打开第 12 话，并从上次中断的 08:00 继续播放。',
    }
  }

  if (/库|库存|有什么|列表|list/.test(m)) {
    const watching = demoState.animes.filter((a) => a.status === 'WATCHING')
    return {
      before: '看一下你的番剧库。',
      tool: {
        name: 'listLibrary',
        args: { status: 'WATCHING' },
        result: `共 ${demoState.animes.length} 部，其中在看 ${watching.length} 部`,
      },
      after: `你现在有 ${demoState.animes.length} 部番剧，其中 ${watching.length} 部在看：${watching
        .map((a) => a.title)
        .join('、')}。要我帮你看看哪部有新集可以下吗？`,
    }
  }

  if (/进度|下载好了|status/.test(m)) {
    const running = demoState.downloads.filter((d) => d.state === 'downloading')
    return {
      before: '读一下 qBittorrent 的任务列表。',
      tool: {
        name: 'getDownloadStatus',
        args: {},
        result: `${demoState.downloads.length} 个任务，${running.length} 个正在下载`,
      },
      after: `当前有 ${demoState.downloads.length} 个任务，其中 ${running.length} 个在下载中。最快的那个大概还有 4 秒收尾，完成后我会自动登记到剧集里。`,
    }
  }

  return {
    before: '我可以帮你找资源、提交下载、查库存，或者直接拉起播放器。',
    tool: {
      name: 'listLibrary',
      args: {},
      result: `番剧库中现有 ${demoState.animes.length} 部作品`,
    },
    after:
      '试试这样说：「帮我把芙莉莲第 12 集下了」「我现在有哪些番在看」「播放夏日重现第 18 集」。',
  }
}

function emit(onEvent: (e: unknown) => void, event: AiStreamEvent) {
  onEvent(event)
}

export async function runDemoStream(
  body: unknown,
  onEvent: (e: unknown) => void,
  signal?: AbortSignal,
): Promise<void> {
  const message = (body as { message?: string })?.message ?? ''
  const script = pickScript(message)
  if (signal?.aborted) return

  await demoDelay(420)

  for (const ch of script.before) {
    if (signal?.aborted) return
    emit(onEvent, { type: 'text', content: ch })
    await sleep(14)
  }

  if (script.tool) {
    await sleep(240)
    emit(onEvent, { type: 'tool', name: script.tool.name, args: script.tool.args })
    await demoDelay(760)
    emit(onEvent, { type: 'tool', name: script.tool.name, args: script.tool.args, result: script.tool.result })
  }

  await sleep(260)
  for (const ch of script.after) {
    if (signal?.aborted) return
    emit(onEvent, { type: 'text', content: ch })
    await sleep(16)
  }

  emit(onEvent, { type: 'done' })
}
