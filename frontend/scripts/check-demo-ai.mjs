#!/usr/bin/env node
/**
 * 守住「演示模式跟上了 AI 归类链路与删除确认」。
 *
 * 为什么需要它：后端连不上时前端会掉进演示模式。这条链路一旦没跟上，
 * 用户点确认会看到「演示模式未实现该接口：POST /ai/confirmations/...」——
 * 一个和真实成败毫无关系、却看着像 bug 的提示。
 *
 * 这里所有的失败都是**静默**的：分支顺序写反只会答错一句话，路由正则写错只会答 501，
 * 没有任何东西会报错。所以必须真把仓库里那份真的模块打出来跑，断言行为而不是源码文字。
 *
 * 做法：用 esbuild 把真的 `src/api/demoRouter.ts` 与 `src/api/demoStream.ts`
 * （连同它们依赖的 demoStore / demoData / demoHelpers / demoRoutes* / utils/status）
 * 打成一个 node 能跑的包 —— 整条演示模块图里没有 axios、也不引用 `@/api`，
 * 所以真模块可以直接打，不需要任何网络桩。随后：
 *   · 调用真的 matchDemoRoute，断言确认路由真的接上（不是掉进 501 兜底）
 *   · 断言取消不改动、确认真删、未知 hash 不崩
 *   · 调用真的 pickScript，按**工具名**（不是文案）辨认分支，钉死「删除/归类必须在下载之前」
 *   · 驱动真的 runDemoStream，断言 confirm 事件的 id 就等于那条删除脚本的 torrentHash
 *     （这是让演示删除路由能找到那一行的跨文件不变量，别处没有东西验它）
 *   · 断言未知 hash 的回复**不是**「已删」那一句，反之亦然（方向断言，两边都不能混成一句）
 *   · 断言归类脚本里的「已登记 N 集」的 N 来自真 demoImportResult（写死一个数就会红）
 *   · 断言「下完没」的判据是 downloadCompleted（看 state），不是 progress>=1
 *   · 断言下载列表为空时不推删除确认（不能给一张删不掉的确认卡）
 *
 * 每个场景都用 `?v=N` 重新 import 一次真包，拿到全新的 module 单例（全新的 demoState），
 * 免得上一个场景改过的 state 把下一个场景搅乱。
 *
 * 跑法：`node scripts/check-demo-ai.mjs`（或 `npm run test:frontend` / `npm run test:demo`）。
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
   打真包：入口只是把真模块再导出一遍，方便从 node 侧直接调。
   ------------------------------------------------------------------ */
const ENTRY = `
import { matchDemoRoute } from '@/api/demoRouter'
import { demoState } from '@/api/demoStore'
import { pickScript, runDemoStream } from '@/api/demoStream'
import { demoImportResult } from '@/api/demoRoutesResource'
import { downloadCompleted } from '@/utils/status'

export { matchDemoRoute, demoState, pickScript, runDemoStream, demoImportResult, downloadCompleted }
`

async function buildBundle() {
  const esbuild = await loadEsbuild()
  const workdir = mkdtempSync(path.join(tmpdir(), 'demo-ai-'))
  const entryPath = path.join(workdir, 'entry.ts')
  const outfile = path.join(workdir, 'bundle.mjs')
  writeFileSync(entryPath, ENTRY)

  await esbuild.build({
    entryPoints: [entryPath],
    bundle: true,
    platform: 'node',
    format: 'esm',
    outfile,
    logLevel: 'warning',
    // demoStore 用 import.meta.env.VITE_DEMO_MODE 判默认模式；node 里没有 .env，
    // 不定义的话模块一加载就 TypeError。这里给个确定值，跟本守卫验的东西无关。
    define: { 'import.meta.env.VITE_DEMO_MODE': '"true"' },
    plugins: [
      {
        name: 'smart-anime-alias',
        setup(build) {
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

// 每次 +1 换一个 URL 查询串 → 重新求值整包 → 拿到全新的 demoState 单例。
let seq = 0
const fresh = () => import(pathToFileURL(outfile).href + '?v=' + ++seq)

try {
  // ---------------------------------------------------------------
  console.log('场景 1：确认路由真的接上了')
  // ---------------------------------------------------------------
  {
    const { matchDemoRoute } = await fresh()
    const res = await matchDemoRoute({
      method: 'POST',
      url: '/api/ai/confirmations/demo-confirm-1',
      data: { approve: true },
    })
    check(
      'POST /api/ai/confirmations/<hash> 落到演示的确认路由（code=0），而不是 501「未实现该接口」',
      res && res.code === 0,
      '若这里 code=501，说明 aiRoutes 没挂进 demoRouter 的 routes 数组。返回 = ' + JSON.stringify(res),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 2：取消确认什么都不改')
  // ---------------------------------------------------------------
  {
    const { matchDemoRoute, demoState } = await fresh()
    // 必须用一个**真实存在**的 hash：否则「先过滤再判 approve」这个错误根本无从暴露
    // （删不存在的行，长度当然不变）。
    const hash = demoState.downloads[0].torrentHash
    const before = demoState.downloads.length
    const res = await matchDemoRoute({
      method: 'POST',
      url: '/api/ai/confirmations/' + hash,
      data: { approve: false },
    })
    check(
      'approve=false 时 code=0、success=true，且下载列表长度不变（取消不能删东西）',
      res && res.code === 0 && res.data && res.data.success === true && demoState.downloads.length === before,
      '若长度变了，说明路由没先看 approve 就动了手。返回 = ' +
        JSON.stringify(res) +
        ' / 长度 ' +
        before +
        ' → ' +
        demoState.downloads.length,
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 3：确认删除真的从列表里去掉那条任务')
  // ---------------------------------------------------------------
  {
    const { matchDemoRoute, demoState } = await fresh()
    const hash = demoState.downloads[0].torrentHash
    const before = demoState.downloads.length
    const res = await matchDemoRoute({
      method: 'POST',
      url: '/api/ai/confirmations/' + hash,
      data: { approve: true },
    })
    const stillThere = demoState.downloads.some((d) => d.torrentHash === hash)
    check(
      'approve=true 时 code=0，且那个 torrentHash 从 demoState.downloads 里消失（下载页真的少一行）',
      res && res.code === 0 && !stillThere && demoState.downloads.length === before - 1,
      '演示 id 就是 torrentHash；若这里没少，演示就在演一个「删了但还在」的假象。返回 = ' +
        JSON.stringify(res) +
        ' / 长度 ' +
        before +
        ' → ' +
        demoState.downloads.length,
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 4：不存在的任务被正常处理，且不得答成「已删」')
  // ---------------------------------------------------------------
  {
    const { matchDemoRoute, demoState } = await fresh()

    // 先跑「无匹配」这一侧：此刻列表是完整的、没人动过，长度基线最干净。
    const beforeNone = demoState.downloads.length
    const resNone = await matchDemoRoute({
      method: 'POST',
      url: '/api/ai/confirmations/' + 'f'.repeat(40),
      data: { approve: true },
    })
    check(
      '对一个不在列表里的 hash，code=0、success=true、长度不变（只断言形状，不钉那句话）',
      resNone && resNone.code === 0 && resNone.data && resNone.data.success === true && demoState.downloads.length === beforeNone,
      '返回 = ' + JSON.stringify(resNone) + ' / 长度 ' + beforeNone + ' → ' + demoState.downloads.length,
    )
    const msgNone = resNone && resNone.data ? resNone.data.message : undefined
    const removedNone = beforeNone - demoState.downloads.length

    // 再跑「真删」这一侧：换一个**真在列表里**的 hash，它必然删掉一条 ——
    // 于是它那句回复和「无匹配」那句必须是**两句不同的话**。
    // 只钉「两句不能相同」这个方向，不钉任何一句的原话：改文案不会红，两边被合成一句才会红。
    const realHash = demoState.downloads[0].torrentHash
    const beforeReal = demoState.downloads.length
    const resReal = await matchDemoRoute({
      method: 'POST',
      url: '/api/ai/confirmations/' + realHash,
      data: { approve: true },
    })
    const msgReal = resReal && resReal.data ? resReal.data.message : undefined
    const removedReal = beforeReal - demoState.downloads.length

    check(
      '真删一条：列表真的少一条，且它的回复与「无匹配」那句不是同一句（真删掉了才配说删）',
      removedReal === 1 && typeof msgReal === 'string' && msgReal.length > 0 && msgReal !== msgNone,
      '真删回复 = ' + JSON.stringify(msgReal) + ' / 无匹配回复 = ' + JSON.stringify(msgNone),
    )
    check(
      '无匹配：列表一条没少，且它的回复与「真删」那句不是同一句（没删掉就不许答成已删）',
      removedNone === 0 && typeof msgNone === 'string' && msgNone.length > 0 && msgNone !== msgReal,
      '无匹配回复 = ' + JSON.stringify(msgNone) + ' / 真删回复 = ' + JSON.stringify(msgReal),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 5：分支顺序 —— 按工具名辨认，不认文案')
  // ---------------------------------------------------------------
  {
    // 删除：'把那个合集删了' 是界面常用的说法 —— 必须在默认分支之前命中删除
    const a = await fresh()
    const del = a.pickScript('把那个合集删了')
    const delNames = (del.tools ?? []).map((t) => t.name)
    check(
      '「把那个合集删了」→ 工具恰好是 [deleteDownload]，并带 id/action/summary 齐全的确认卡片',
      JSON.stringify(delNames) === JSON.stringify(['deleteDownload']) &&
        !!del.confirm &&
        typeof del.confirm.id === 'string' &&
        del.confirm.id.length > 0 &&
        typeof del.confirm.action === 'string' &&
        del.confirm.action.length > 0 &&
        typeof del.confirm.summary === 'string' &&
        del.confirm.summary.length > 0,
      '工具 = ' + JSON.stringify(delNames) + ' / confirm = ' + JSON.stringify(del.confirm),
    )

    // 这条才是「删除必须排在下载之前」的证明：这句话同时含「下载」和「删了」。
    // 若删除分支被挪到下载分支之后，它会被 /下|下载|down/ 抢走变成 [searchResources]。
    const a2 = await fresh()
    const delShadowed = a2.pickScript('把那个下载任务删了')
    const delShadowedNames = (delShadowed.tools ?? []).map((t) => t.name)
    check(
      '「把那个下载任务删了」（同时含「下载」和「删了」）→ 仍是 [deleteDownload]，没有被打包进下载分支',
      JSON.stringify(delShadowedNames) === JSON.stringify(['deleteDownload']),
      '若这里是 [searchResources]，说明删除分支被排到了下载分支之后。工具 = ' +
        JSON.stringify(delShadowedNames),
    )

    // 归类：'把没归类的合集归一下' 故意含「下」—— 正是这条保护了顺序
    const b = await fresh()
    const cls = b.pickScript('把没归类的合集归一下')
    const clsNames = (cls.tools ?? []).map((t) => t.name)
    check(
      '「把没归类的合集归一下」（故意含「下」）→ 工具恰好是 [listUnclassifiedDownloads, classifyDownload]，且没有确认卡片',
      JSON.stringify(clsNames) === JSON.stringify(['listUnclassifiedDownloads', 'classifyDownload']) &&
        !cls.confirm,
      '若这里是 [searchResources]，说明归类分支排到了下载分支之后。工具 = ' +
        JSON.stringify(clsNames) +
        ' / confirm = ' +
        JSON.stringify(cls.confirm),
    )

    // 下载分支不能因为前插了两条而回归
    const c = await fresh()
    const dl = c.pickScript('帮我把芙莉莲下了')
    const dlNames = (dl.tools ?? []).map((t) => t.name)
    check(
      '「帮我把芙莉莲下了」→ 仍是 [searchResources]（下载分支没被新分支抢走）',
      JSON.stringify(dlNames) === JSON.stringify(['searchResources']),
      '工具 = ' + JSON.stringify(dlNames),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 6：删除脚本发出的事件序列与跨文件不变量')
  // ---------------------------------------------------------------
  {
    const { runDemoStream } = await fresh()
    const events = []
    await runDemoStream({ message: '把那个合集删了' }, (e) => events.push(e))

    const delTools = events.filter((e) => e.type === 'tool' && e.name === 'deleteDownload')
    const awaiting = delTools.find((e) => typeof e.result === 'string' && e.result.includes('awaiting_confirmation'))
    check(
      'deleteDownload 工具的结果如实报告「在等确认」（result 含 awaiting_confirmation），不是「已删除」',
      !!awaiting,
      '若结果为「已删除」，演示就比真后端乐观了。tool 事件 = ' + JSON.stringify(delTools),
    )

    const confirms = events.filter((e) => e.type === 'confirm')
    const confirmIdx = events.findIndex((e) => e.type === 'confirm')
    const doneIdx = events.findIndex((e) => e.type === 'done')
    const lastTool = delTools[delTools.length - 1]
    const toolHash = lastTool && lastTool.args ? lastTool.args.torrentHash : undefined

    check(
      '恰好推一张确认卡片，且在 done 之前到达',
      confirms.length === 1 && confirmIdx > -1 && doneIdx > -1 && confirmIdx < doneIdx,
      '事件类型序列 = ' +
        JSON.stringify(events.map((e) => e.type + (e.name ? ':' + e.name : ''))) +
        ' / confirm 个数 = ' +
        confirms.length,
    )
    check(
      '确认卡片的 id 恰好等于同一条删除脚本里 deleteDownload 参数的 torrentHash（演示删除靠它找到那一行）',
      !!confirms[0] &&
        typeof toolHash === 'string' &&
        toolHash.length > 0 &&
        confirms[0].id === toolHash,
      'confirm.id = ' +
        JSON.stringify(confirms[0] && confirms[0].id) +
        ' / 工具参数 torrentHash = ' +
        JSON.stringify(toolHash),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 7：其他对话没被改坏')
  // ---------------------------------------------------------------
  {
    const { runDemoStream } = await fresh()
    const events = []
    await runDemoStream({ message: '帮我把芙莉莲下了' }, (e) => events.push(e))
    check(
      '「帮我把芙莉莲下了」照旧先推 searchResources 工具、再推 done',
      events.some((e) => e.type === 'tool' && e.name === 'searchResources') &&
        events.some((e) => e.type === 'done'),
      '事件类型序列 = ' + JSON.stringify(events.map((e) => e.type + (e.name ? ':' + e.name : ''))),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 8：归类脚本里的集数来自真源头，不是写死的')
  // ---------------------------------------------------------------
  {
    const { pickScript, demoState, demoImportResult, downloadCompleted } = await fresh()
    // 脚本要归类的那条「待归类」任务：用**与真源头相同的判据**先找出来。
    // 这样「脚本算出的集数」和「真源头算出的集数」就是同一条任务的同一份数据。
    const pending = demoState.downloads.find((d) => !d.animeId && downloadCompleted(d.state))
    // 在**副本**上跑真 demoImportResult 求「应登记的集数」——副本不会碰到 demoState，
    // 脚本稍后看到的 state 完全不受影响（真源头会给它置 imported=true，那是它的副作用，别去惊动）。
    const expected = demoImportResult({ ...pending, animeId: demoState.animes[0].id, imported: false })

    const script = pickScript('把没归类的合集归一下')
    const clsTool = (script.tools ?? []).find((t) => t.name === 'classifyDownload')

    check(
      '归类脚本汇报的「已登记 N 集」就是真 demoImportResult 的原话（集数被换成写死的数就会红）',
      !!expected &&
        !!clsTool &&
        clsTool.result === expected.message &&
        script.after === expected.message,
      '真源头 demoImportResult = ' +
        JSON.stringify(expected && expected.message) +
        ' / 脚本 after = ' +
        JSON.stringify(script.after) +
        ' / classifyDownload.result = ' +
        JSON.stringify(clsTool && clsTool.result),
    )
    check(
      '脚本里的集数 == 真 demoImportResult 的 importedEpisodes（数据值，照字面比也不冤）',
      !!expected &&
        expected.importedEpisodes > 0 &&
        String(script.after).includes(String(expected.importedEpisodes)) &&
        !!clsTool &&
        String(clsTool.result).includes(String(expected.importedEpisodes)),
      '真源头 importedEpisodes = ' +
        (expected && expected.importedEpisodes) +
        ' / 脚本 after = ' +
        JSON.stringify(script.after),
    )
  }

  // ---------------------------------------------------------------
  console.log('场景 9：「下完没」看 state 不看 progress')
  // ---------------------------------------------------------------
  {
    const { pickScript, demoState } = await fresh()
    const original = demoState.downloads
    // 造出演示数据区分不开、现实里却真实存在的形态：种子因为「有文件没勾选」卡在 0.99x，
    // 但 state 已经是 uploading —— 真后端认它「下完了」，前端若用 progress>=1 判就永远点不到「归类」。
    const stuck = {
      ...original[0],
      id: 9001,
      torrentHash: 'b'.repeat(40),
      name: '[测试] 卡在 0.99 的合集 [01-03][简体][1080P][MP4]',
      animeId: null,
      progress: 0.99,
      state: 'uploading',
      stateText: '做种中',
      imported: false,
    }
    // 插到最前面，保证 find 先看见它 —— 否则第 6 条老数据会替它顶包，区分不出判据用错。
    demoState.downloads = [stuck, ...original]

    const script = pickScript('把没归类的合集归一下')
    const picked = (script.tools ?? []).find((t) => t.name === 'classifyDownload')
    check(
      'state 已下完、progress 却远不到 1 的任务，照样被当成「待归类」候选（判据必须是 downloadCompleted，不是 progress>=1）',
      !!picked && picked.args.torrentHash === stuck.torrentHash,
      '期望挑中 = ' +
        stuck.torrentHash +
        ' / 实际 = ' +
        JSON.stringify(picked && picked.args.torrentHash),
    )

    demoState.downloads = original
  }

  // ---------------------------------------------------------------
  console.log('场景 10：下载列表为空时的删除脚本')
  // ---------------------------------------------------------------
  {
    const { pickScript, demoState } = await fresh()
    const original = demoState.downloads
    demoState.downloads = []

    const script = pickScript('把那个合集删了')
    const names = (script.tools ?? []).map((t) => t.name)
    check(
      '下载列表为空时，删除脚本不带确认卡片、也不含 deleteDownload 工具（不能给一张删不掉的确认卡）',
      !script.confirm && !names.includes('deleteDownload'),
      'confirm = ' + JSON.stringify(script.confirm) + ' / 工具 = ' + JSON.stringify(names),
    )

    demoState.downloads = original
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
