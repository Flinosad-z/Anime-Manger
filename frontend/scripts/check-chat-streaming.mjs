#!/usr/bin/env node
/**
 * 守住「AI 助手的回复会边流边显示在界面上」。
 *
 * 为什么需要它：这个 bug 的表现是——**数据一条不差地进了 store，界面上却一直空白，
 * 手动刷新整页才看得到**。接口 200、后端日志干净、store 里内容完整、
 * `vue-tsc --noEmit` 也完全无感。只有真的把 store 装进 Vue 里渲染一次，才看得见它坏在哪。
 *
 * 做法：用 esbuild 把**仓库里那份真的 `src/stores/chat.ts`** 打成一个 node 能跑的包，
 * 只把最外层的网络（`@/api` 的 `streamSSE`）换成按剧本喂事件的假实现；组件树照
 * `ChatView.vue` → `ChatMessageItem.vue` 的结构搭，用 Vue 的 `createRenderer` 装一个
 * 能记录「这一帧渲染出了什么」的假渲染器。于是可以断言：
 *   · 流式过程中界面出现过「只有第一段增量」的样子 —— 证明是逐段渲染，不是最后一次性补上
 *   · 一轮结束后界面上的文字就是完整回复
 *   · 工具步骤先显示「进行中」、拿到结果后变成「完成」，且文案跟着翻（不能一直写着「正在…」）
 *   · 结束后光标（`message.streaming`）真的落下去
 *   · 出错时错误文案会显示出来
 *
 * 跑法：`node scripts/check-chat-streaming.mjs`（或 `npm run test:frontend`）。
 *
 * 注意：这里验的是**真的 store**，只有网络那一层是假的。所以它守得住
 * 「把回复对象改成裸对象」这类改动 —— 那种改动下下面每一条都会红。
 */
import { createRequire } from 'node:module'
import { mkdtempSync, writeFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const frontendRoot = path.resolve(here, '..')

/* ------------------------------------------------------------------
   沙箱适配：Linux 上跑时，本机的 node_modules 里是 Windows 版 esbuild（原生二进制，
   换平台跑不了）。用 ESBUILD_MODULE 指到一份本平台的 esbuild 即可；在 Windows 上
   直接跑不用管这个变量，走下面默认那条。
   ------------------------------------------------------------------ */
async function loadEsbuild() {
  const override = process.env.ESBUILD_MODULE
  if (override) {
    return (await import(pathToFileURL(override).href)).default
  }
  const require = createRequire(path.join(frontendRoot, 'package.json'))
  return require('esbuild')
}

/* ------------------------------------------------------------------
   假的两层：网络层（按剧本喂事件）+ 渲染层（记录渲染出了什么）
   ------------------------------------------------------------------ */

const API_STUB = `
let script: unknown[] = []
let delay = 0
let failure: string | null = null

export function __setScript(events: unknown[], ms: number) {
  script = events
  delay = ms
  failure = null
}

export function __setFailure(message: string) {
  script = []
  delay = 0
  failure = message
}

/** 只替换网络这一层：按剧本把事件交给 onEvent，然后正常 resolve */
export async function streamSSE(
  _url: string,
  _body: unknown,
  onEvent: (payload: unknown) => void,
  signal?: AbortSignal,
): Promise<void> {
  if (failure) throw new Error(failure)
  for (const event of script) {
    if (signal?.aborted) return
    await new Promise((resolve) => setTimeout(resolve, delay))
    onEvent(event)
  }
}

export const aiApi = {
  history: async () => [],
  clear: async () => undefined,
}
export const describeError = (err: unknown) => String((err as Error)?.message ?? err)
export const toChatMessages = (raw: unknown) => (Array.isArray(raw) ? raw : [])
`

const ENTRY = `
import { createRenderer, defineComponent, h, nextTick } from 'vue'
import { createPinia } from 'pinia'
import { useChatStore } from '@/stores/chat'
import { __setScript, __setFailure } from '@/api'

type N = any

/** 最小假渲染器：不碰 DOM，只把「渲染出了什么」记下来 */
const renderer = createRenderer<N, N>({
  createElement: (type: string) => ({ type, children: [] as N[] } as N),
  createText: (text: string) => ({ text } as N),
  createComment: (text: string) => ({ comment: text } as N),
  setText: (node: N, text: string) => { node.text = text },
  setElementText: (el: N, text: string) => { el.text = text },
  insert: (child: N, parent: N, anchor?: N) => {
    if (!parent.children) return
    if (anchor) {
      const at = parent.children.indexOf(anchor)
      parent.children.splice(at < 0 ? parent.children.length : at, 0, child)
    } else {
      parent.children.push(child)
    }
    child.parent = parent
  },
  remove: (child: N) => {
    const parent = child.parent
    if (!parent || !parent.children) return
    const at = parent.children.indexOf(child)
    if (at > -1) parent.children.splice(at, 1)
  },
  parentNode: (node: N) => node?.parent ?? null,
  nextSibling: (node: N) => {
    const parent = node?.parent
    if (!parent || !parent.children) return null
    return parent.children[parent.children.indexOf(node) + 1] ?? null
  },
  patchProp: () => {},
  querySelector: () => null,
  setScopeId: (el: N) => el,
  cloneNode: (node: N) => JSON.parse(JSON.stringify(node)),
  insertStaticContent: () => [null, null],
})

function flatten(node: N): string {
  if (!node) return ''
  if (typeof node.text === 'string') return node.text
  if (typeof node.comment === 'string') return '<!--' + node.comment + '-->'
  if (Array.isArray(node.children)) return node.children.map(flatten).join('')
  return ''
}

/**
 * 一条消息，结构照 ChatMessageItem.vue：**步骤列表和正文都要画**（不是二选一），
 * 流式时正文后面跟一个光标。每次渲染都把当时看到的东西记进 snapshots ——
 * 断言「中途渲染过什么」靠的就是它。
 */
function makeMessageItem(snapshots: any[]) {
  return defineComponent({
    props: { message: { type: Object, required: true } },
    setup(props) {
      return () => {
        const message: any = props.message
        const steps = message.steps ?? []
        snapshots.push({
          content: message.content,
          streaming: message.streaming === true,
          error: message.error === true,
          steps: steps.map((step: any) => ({ label: step.label, status: step.status })),
        })

        const nodes: N[] = []
        if (steps.length) {
          nodes.push(
            h(
              'ol',
              { class: 'steps' },
              steps.map((step: any) =>
                h(
                  'li',
                  { class: 'step ' + step.status },
                  step.label + (step.status === 'running' ? ' [进行中]' : ' [完成]'),
                ),
              ),
            ),
          )
        }
        if (message.content) {
          nodes.push(
            h(
              'p',
              { class: message.error ? 'msg-text error' : 'msg-text' },
              message.content + (message.streaming ? '[光标]' : ''),
            ),
          )
        } else if (message.streaming && !steps.length) {
          // 流式刚打开、还没有任何内容时，照 ChatMessageItem 那样给一个占位
          nodes.push(h('p', { class: 'msg-text pending' }, '[等待]'))
        }
        return h('div', { class: 'msg ' + message.role }, nodes)
      }
    },
  })
}

/**
 * 建一棵新的组件树。每个场景都要新的 —— 真应用里 pinia 是单例，这里为了互不干扰
 * 每次重新建，否则上一个场景的残留会把断言搅乱。
 */
export function mountChat() {
  const snapshots: any[] = []
  const ChatMessageItem = makeMessageItem(snapshots)

  let tree: N = null
  const ChatView = defineComponent({
    setup() {
      const chat = useChatStore()
      return () => {
        tree = h('div', [
          ...chat.messages.map((message: any) => h(ChatMessageItem, { message, key: message.id })),
          h('span', { class: 'composer-state' }, String(chat.streaming)),
        ])
        return tree
      }
    },
  })

  const app = renderer.createApp(ChatView)
  app.use(createPinia())
  const container: N = { children: [] }
  app.mount(container)

  return {
    chat: useChatStore(),
    snapshots,
    /** 界面上现在显示的全部文字 */
    text: () => flatten(container),
    setScript: __setScript,
    setFailure: __setFailure,
    flush: () => nextTick(),
  }
}
`

async function buildBundle() {
  const esbuild = await loadEsbuild()
  const workdir = mkdtempSync(path.join(tmpdir(), 'chat-streaming-'))
  const stubPath = path.join(workdir, 'api-stub.ts')
  const entryPath = path.join(workdir, 'entry.ts')
  const outfile = path.join(workdir, 'bundle.mjs')
  writeFileSync(stubPath, API_STUB)
  writeFileSync(entryPath, ENTRY)

  await esbuild.build({
    entryPoints: [entryPath],
    bundle: true,
    platform: 'node',
    format: 'esm',
    outfile,
    logLevel: 'warning',
    // vue / pinia 从项目自己的 node_modules 解析
    nodePaths: [path.join(frontendRoot, 'node_modules')],
    plugins: [
      {
        name: 'smart-anime-alias',
        setup(build) {
          build.onResolve({ filter: /^@\/api$/ }, () => ({ path: stubPath }))
          build.onResolve({ filter: /^@\// }, (args) => {
            const rel = args.path.slice(2)
            const abs = path.join(frontendRoot, 'src', rel)
            return { path: /\.[a-z]+$/.test(rel) ? abs : abs + '.ts' }
          })
        },
      },
    ],
  })
  return { outfile, workdir }
}

/* ------------------------------------------------------------------
   跑场景
   ------------------------------------------------------------------ */

let failed = 0
function check(label, ok, detail) {
  if (ok) {
    console.log('  ok    ' + label)
  } else {
    failed += 1
    console.log('  FAIL  ' + label)
    if (detail !== undefined) console.log('        ' + detail)
  }
}

const { outfile, workdir } = await buildBundle()
const { mountChat } = await import(pathToFileURL(outfile).href)

try {
  // ---------------------------------------------------------------
  console.log('场景 1：一轮带工具调用的对话')
  // ---------------------------------------------------------------
  {
    const app = mountChat()
    app.setScript(
      [
        { type: 'tool', name: 'searchResources', args: { keyword: '魔法少女奈叶 无印' } },
        { type: 'tool', name: 'searchResources', result: { total: 12 } },
        { type: 'text', content: '找到 12 条' },
        { type: 'text', content: '，正在提交 11.9G 的合集。' },
      ],
      5,
    )
    await app.chat.send('帮我下魔法少女奈叶 无印')
    await app.flush()

    const full = '找到 12 条，正在提交 11.9G 的合集。'
    const texts = app.snapshots.map((s) => s.content)

    check(
      '流式过程中出现过「只有第一段增量」的渲染（说明是逐段显示，不是最后一次性补上）',
      texts.includes('找到 12 条'),
      '历次渲染的正文 = ' + JSON.stringify(texts),
    )
    check(
      '一轮结束后，界面上的文字就是完整回复',
      app.text().includes(full),
      '界面文字 = ' + JSON.stringify(app.text()) + ' / store 里 = ' + JSON.stringify(full),
    )
    const allSteps = app.snapshots.map((s) => s.steps)
    check(
      '工具步骤先显示「进行中」、拿到结果后变成「完成」',
      allSteps.some((steps) => steps.some((step) => step.status === 'running')) &&
        allSteps.some((steps) => steps.some((step) => step.status === 'done')),
      '历次步骤 = ' + JSON.stringify(allSteps),
    )

    // 文案也要跟着翻：界面同时画 step.label 和状态角标，只改 status 会变成
    // 「正在搜索 mikan 资源」配一个「✓ 完成」。这里不写死具体文案，只要求
    // 「最后的文案不能再是进行中那一句」—— 改文案不会碰红，改漏了才会。
    const runningLabels = [
      ...new Set(
        app.snapshots.flatMap((s) =>
          s.steps.filter((step) => step.status === 'running').map((step) => step.label),
        ),
      ),
    ]
    const finalLabels = app.snapshots[app.snapshots.length - 1].steps.map((step) => step.label)
    check(
      '步骤文案跟着状态翻过来（不能做完了还一直写着「正在…」）',
      finalLabels.length > 0 &&
        finalLabels.every((label) => !runningLabels.includes(label)) &&
        runningLabels.every((label) => !app.text().includes(label)),
      '进行中的文案 = ' + JSON.stringify(runningLabels) + ' / 最后的文案 = ' + JSON.stringify(finalLabels),
    )
    check(
      '结束后光标落下去（消息自己的 streaming 标志真的更新了）',
      app.snapshots[app.snapshots.length - 1].streaming === false,
      '最后一次渲染的 streaming = ' + app.snapshots[app.snapshots.length - 1].streaming,
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 2：一轮纯文本对话（不调工具）')
  // ---------------------------------------------------------------
  {
    const app = mountChat()
    app.setScript(
      [
        { type: 'text', content: '你现在有 ' },
        { type: 'text', content: '3 部番在看。' },
      ],
      5,
    )
    await app.chat.send('我现在有哪些番在看')
    await app.flush()

    const texts = app.snapshots.map((s) => s.content)
    check(
      '没有工具调用时，回复照样逐段显示',
      texts.includes('你现在有 ') && app.text().includes('你现在有 3 部番在看。'),
      '历次渲染的正文 = ' + JSON.stringify(texts),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 3：后端不可用')
  // ---------------------------------------------------------------
  {
    const app = mountChat()
    app.setFailure('无法连接后端服务')
    await app.chat.send('帮我在 mikan 上搜一下芙莉莲的 1080p')
    await app.flush()

    const last = app.snapshots[app.snapshots.length - 1]
    check(
      '出错时错误文案会显示在界面上（而不是留一个空白气泡）',
      app.text().includes('AI 助手暂时不可用') && last.error === true,
      '界面文字 = ' + JSON.stringify(app.text()),
    )
  }
} finally {
  rmSync(workdir, { recursive: true, force: true })
}

console.log('')
if (failed > 0) {
  console.log(failed + ' 项不通过')
  process.exit(1)
}
console.log('全部通过')
