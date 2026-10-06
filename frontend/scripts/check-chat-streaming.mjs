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
import { mkdtempSync, readFileSync, writeFileSync, rmSync } from 'node:fs'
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

/** 记下每一次确认点击，用来断言「点了几次、点的哪一边」 */
export const __confirmCalls: { id: string; approve: boolean }[] = []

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
  history: async () => ({ messages: [], pendingConfirms: [] }),
  clear: async () => undefined,
  confirm: async (id: string, approve: boolean) => {
    __confirmCalls.push({ id, approve })
    return {
      success: true,
      message: approve ? '已删除该下载任务，并删除了磁盘文件。' : '已取消，什么都没有改动。',
    }
  },
}
/** 下载 store 会被 chat store 间接拉进来（确认成功后刷一次下载页），所以这个也要有 */
export const downloadApi = {
  list: async () => [],
}
export const describeError = (err: unknown) => String((err as Error)?.message ?? err)
export const toChatMessages = (raw: unknown) => (Array.isArray(raw) ? raw : [])
`

const ENTRY = `
import { createRenderer, defineComponent, h, nextTick } from 'vue'
import { createPinia } from 'pinia'
import { useChatStore } from '@/stores/chat'
import { __setScript, __setFailure, __confirmCalls } from '@/api'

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
          confirms: (message.confirms ?? []).map((c: any) => ({ id: c.id, status: c.status })),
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

        // 待确认卡片。镜像必须和 ChatMessageItem + ConfirmCard 一致：
        // 待确认时给两个按钮，点完之后按钮消失、变成一行结果。
        const confirms = message.confirms ?? []
        if (confirms.length) {
          nodes.push(
            h(
              'div',
              { class: 'confirms' },
              confirms.map((c: any) =>
                h(
                  'div',
                  { class: 'confirm ' + c.status },
                  c.summary +
                    (c.status === 'pending' ? '[确认][取消]' : '<' + c.status + '>' + (c.message ?? '')),
                ),
              ),
            ),
          )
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
  // 每个场景都要新的 app，确认调用记录也跟着重来 —— 否则上一个场景的点击
  // 会算到这一个场景头上（存储模块是单例，mountChat 之间会共享这个数组）。
  __confirmCalls.length = 0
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
    confirmCalls: __confirmCalls,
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

  // ---------------------------------------------------------------
  console.log('场景 4：待确认的删除卡片')
  // ---------------------------------------------------------------
  {
    const app = mountChat()
    app.setScript(
      [
        { type: 'tool', name: 'deleteDownload', args: { torrentHash: 'abc', deleteFiles: true } },
        {
          type: 'tool',
          name: 'deleteDownload',
          args: { torrentHash: 'abc', deleteFiles: true },
          result: '{"status":"awaiting_confirmation"}',
        },
        { type: 'text', content: '我没有直接删，' },
        { type: 'text', content: '界面上有一张确认卡片，你点一下才会删。' },
        {
          type: 'confirm',
          id: 'c1',
          action: 'deleteDownload',
          summary: '删除下载任务《无职转生 01-23合集》，并删除磁盘文件（约 18.4 GB）',
        },
      ],
      5,
    )
    await app.chat.send('把那个合集删了')
    await app.flush()

    check(
      '后端给的确认事件真的画到了界面上（不是只进了 store）',
      app.text().includes('无职转生 01-23合集') && app.text().includes('[确认]'),
      '界面文字 = ' + JSON.stringify(app.text()),
    )

    // 新工具也要有中文文案。漏了不会报错，界面会写「正在执行 deleteDownload」。
    const runningLabels = [
      ...new Set(
        app.snapshots.flatMap((s) =>
          s.steps.filter((step) => step.status === 'running').map((step) => step.label),
        ),
      ),
    ]
    check(
      '新工具的运行中文案是中文（不能把英文工具名直接摆给用户）',
      runningLabels.every((label) => !/[A-Za-z]/.test(label)),
      '进行中的文案 = ' + JSON.stringify(runningLabels),
    )
    check(
      '待确认时界面上有按钮，且还没执行过',
      app.confirmCalls.length === 0,
      '调用记录 = ' + JSON.stringify(app.confirmCalls),
    )

    await app.chat.confirmPending('c1', true)
    await app.flush()

    check(
      '点确认之后按钮收起来、结果文案出现',
      !app.text().includes('[确认]') && app.text().includes('已删除该下载任务'),
      '界面文字 = ' + JSON.stringify(app.text()),
    )
    check(
      '点确认只调用一次，带的是 approve=true',
      app.confirmCalls.length === 1 && app.confirmCalls[0].approve === true,
      '调用记录 = ' + JSON.stringify(app.confirmCalls),
    )

    // 连点第二次：后端那边同一条动作取过即失效，前端不该再发一次请求
    await app.chat.confirmPending('c1', true)
    check(
      '已经处理过的卡片再点不会有第二次请求',
      app.confirmCalls.length === 1,
      '调用记录 = ' + JSON.stringify(app.confirmCalls),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 5：取消确认')
  // ---------------------------------------------------------------
  {
    const app = mountChat()
    app.setScript(
      [
        { type: 'text', content: '好的，' },
        {
          type: 'confirm',
          id: 'c2',
          action: 'deleteDownload',
          summary: '删除下载任务《某某合集》，保留磁盘文件',
        },
      ],
      5,
    )
    await app.chat.send('算了先别删')
    await app.flush()

    await app.chat.confirmPending('c2', false)
    await app.flush()

    check(
      '取消时带的是 approve=false，界面如实显示已取消',
      app.confirmCalls.length === 1 &&
        app.confirmCalls[0].approve === false &&
        app.text().includes('什么都没有改动'),
      '调用记录 = ' + JSON.stringify(app.confirmCalls) + ' / 界面 = ' + JSON.stringify(app.text()),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 6：真模板的接线（直接读盘上的 .vue，不看镜像）')
  // ---------------------------------------------------------------
  {
    // 上面那个组件是照真 SFC 手抄的镜像 —— 真 SFC 进不了 esbuild（没有 Vue 插件），
    // 只能手搭。抄的东西一旦和真文件跑偏，上面的场景会绿着，界面上却什么都没有。
    // 所以这几条直接读真文件，守住「卡片真的画在真模板上、决定真的引到 store」。
    //
    // 只认接线方向，不认格式：这些正则用「引号外不跨 >」的方式吃下整个开始标签，
    // 缩进、属性顺序、引号风格怎么改都不影响；接线被拆掉才会红。
    //
    // 先去掉 HTML 注释再匹配：把整个 <ConfirmCard> 块用 <!-- --> 包起来，卡片照样
    // 不渲染，可注释里的字还留在文件里 —— 光靠「找得到这串字」会漏过去。
    const stripComments = (src) => src.replace(/<!--[\s\S]*?-->/g, '')
    const readSource = (rel) =>
      stripComments(readFileSync(path.join(frontendRoot, 'src', rel), 'utf8'))

    const itemSource = readSource('components/chat/ChatMessageItem.vue')
    const confirmCardTag = itemSource.match(/<ConfirmCard\b(?:[^>"']|"[^"]*"|'[^']*')*\/?>/)
    const confirmTagText = confirmCardTag ? confirmCardTag[0] : ''

    check(
      '真模板 ChatMessageItem.vue 用 v-for 遍历 confirms 来渲染 ConfirmCard',
      !!confirmCardTag &&
        /\bv-for\s*=\s*(?:"[^"]*\bconfirms\b[^"]*"|'[^']*\bconfirms\b[^']*')/.test(confirmTagText),
      '匹配到的 <ConfirmCard> 标签 = ' + JSON.stringify(confirmCardTag ? confirmCardTag[0] : null),
    )

    check(
      '真模板 ChatMessageItem.vue 的 ConfirmCard 带决定绑定（on-decide/@decide），点了会 emit decide',
      !!confirmCardTag &&
        /(?:on-decide|@decide)/.test(confirmTagText) &&
        /emit\s*\(\s*['"]decide['"]/.test(itemSource),
      '匹配到的 <ConfirmCard> 标签 = ' +
        JSON.stringify(confirmCardTag ? confirmCardTag[0] : null) +
        ' / 文件里 emit decide 调用 = ' +
        String(/emit\s*\(\s*['"]decide['"]/.test(itemSource)),
    )

    const itemTag = readSource('views/ChatView.vue').match(
      /<ChatMessageItem\b(?:[^>"']|"[^"]*"|'[^']*')*\/?>/,
    )
    check(
      '真页面 ChatView.vue 把卡片的决定引到 store（给 ChatMessageItem 绑 @decide="chat.confirmPending"）',
      !!itemTag && /@decide/.test(itemTag[0]) && /chat\.confirmPending/.test(itemTag[0]),
      '匹配到的 <ChatMessageItem> 标签 = ' + JSON.stringify(itemTag ? itemTag[0] : null),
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
