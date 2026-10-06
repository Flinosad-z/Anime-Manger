import type { AiStreamEvent } from './types'
import { demoDelay, demoState } from './demoStore'
import { demoImportResult } from './demoRoutesResource'
import { downloadCompleted } from '@/utils/status'

/* ============================================================
   演示模式下的 AI 流式应答
   按用户意图挑选一条脚本，逐字吐字 + 可视化工具调用步骤
   ============================================================ */

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

interface ScriptTool {
  name: string
  args: Record<string, unknown>
  result: string
}

interface Script {
  tools?: ScriptTool[]
  before: string
  after: string
  confirm?: { id: string; action: string; summary: string }
}

export function pickScript(message: string): Script {
  const m = message.toLowerCase()

  // 破坏性动作分支必须排在下载分支之前：「把那个下载任务删了」「删掉下载」都含「下」，
  // 「把没归类的合集归一下」也含「下」，排在后面就会被下载分支抢走。
  // 删除动词放宽到「删了」：界面上常用的说法就是「把那个合集删了」，
  // 简报里写的 /删除|删掉|delete/ 匹配不到它（含「删了」不含「删除/删掉」），会静默掉进默认分支。
  if (/删除|删掉|删了|delete/.test(m)) {
    const target = demoState.downloads.find((d) => !d.animeId) ?? demoState.downloads[0]
    if (!target) return { before: '现在没有可删的下载任务。', after: '下载列表是空的，没有可删的任务。' }
    return {
      before: '我先把这条任务的信息读出来。',
      tools: [
        {
          name: 'deleteDownload',
          args: { torrentHash: target.torrentHash, deleteFiles: true },
          result: '{"status":"awaiting_confirmation"}',
        },
      ],
      after:
        '我没有直接删。删除是不可逆的，界面上给你留了一张确认卡片，你点「确认删除」才会真的删掉。',
      confirm: {
        id: target.torrentHash,
        action: 'deleteDownload',
        summary: `删除下载任务《${target.name}》，并删除磁盘文件`,
      },
    }
  }

  if (/归类|未归类|classify/.test(m)) {
    const pending = demoState.downloads.find((d) => !d.animeId && downloadCompleted(d.state))
    if (!pending) {
      return { before: '先看一下有没有没归类的任务。', after: '目前没有「已下载完但没归类」的任务。' }
    }
    const anime = demoState.animes[0]
    // 照演示的归类路由那样改 state 再取结果 —— 集数必须来自 demoImportResult，
    // 不能在这里自己编一个「已登记 N 集」（演示模式已经因为这种编数栽过三次）
    pending.animeId = anime.id
    const result = demoImportResult(pending)
    return {
      before: '先找出没归类的合集，再归到对应番剧下。',
      tools: [
        {
          name: 'listUnclassifiedDownloads',
          args: {},
          result: `1 个未归类任务：${pending.name}`,
        },
        {
          name: 'classifyDownload',
          args: { torrentHash: pending.torrentHash, animeId: anime.id },
          result: result.message,
        },
      ],
      after: result.message,
    }
  }

  if (/下|下载|down/.test(m)) {
    return {
      before: '我先把这部番的资源搜一遍，再挑一个最合适的提交下载。',
      tools: [
        {
          name: 'searchResources',
          args: { keyword: '葬送的芙莉莲', resolution: '1080p', language: '简体' },
          result: '命中 8 条资源，已按字幕组优先级排序',
        },
      ],
      after:
        '找到 8 条资源。喵萌奶茶屋的 1080p 简体版本体积最合理（503.9 MB），已经提交到 qBittorrent 开始下载，你可以在「下载管理」里看到实时进度。',
    }
  }

  if (/播放|看|play/.test(m)) {
    return {
      before: '查一下这一集的本地文件。',
      tools: [
        {
          name: 'playEpisode',
          args: { animeId: 1, episodeNo: 12 },
          result: '已定位文件并拉起 PotPlayer，从 08:00 续播',
        },
      ],
      after: '已经让 PotPlayer 打开第 12 话，并从上次中断的 08:00 继续播放。',
    }
  }

  if (/库|库存|有什么|列表|list/.test(m)) {
    const watching = demoState.animes.filter((a) => a.status === 'WATCHING')
    return {
      before: '看一下你的番剧库。',
      tools: [
        {
          name: 'listLibrary',
          args: { status: 'WATCHING' },
          result: `共 ${demoState.animes.length} 部，其中在看 ${watching.length} 部`,
        },
      ],
      after: `你现在有 ${demoState.animes.length} 部番剧，其中 ${watching.length} 部在看：${watching
        .map((a) => a.title)
        .join('、')}。要我帮你看看哪部有新集可以下吗？`,
    }
  }

  if (/进度|下载好了|status/.test(m)) {
    const running = demoState.downloads.filter((d) => d.state === 'downloading')
    return {
      before: '读一下 qBittorrent 的任务列表。',
      tools: [
        {
          name: 'getDownloadStatus',
          args: {},
          result: `${demoState.downloads.length} 个任务，${running.length} 个正在下载`,
        },
      ],
      after: `当前有 ${demoState.downloads.length} 个任务，其中 ${running.length} 个在下载中。最快的那个大概还有 4 秒收尾，完成后我会自动登记到剧集里。`,
    }
  }

  return {
    before: '我可以帮你找资源、提交下载、查库存，或者直接拉起播放器。',
    tools: [
      {
        name: 'listLibrary',
        args: {},
        result: `番剧库中现有 ${demoState.animes.length} 部作品`,
      },
    ],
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

  if (script.tools?.length) {
    for (const item of script.tools) {
      await sleep(240)
      emit(onEvent, { type: 'tool', name: item.name, args: item.args })
      await demoDelay(620)
      emit(onEvent, { type: 'tool', name: item.name, args: item.args, result: item.result })
    }
  }

  await sleep(260)
  for (const ch of script.after) {
    if (signal?.aborted) return
    emit(onEvent, { type: 'text', content: ch })
    await sleep(16)
  }

  if (script.confirm) {
    await sleep(200)
    emit(onEvent, { type: 'confirm', ...script.confirm })
  }

  emit(onEvent, { type: 'done' })
}
