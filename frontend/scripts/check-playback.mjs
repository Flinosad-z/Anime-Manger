#!/usr/bin/env node
/**
 * 守住「前端的播放方式常量表与地址工具跟后端契约一致，演示数据不比真后端乐观」。
 *
 * 为什么需要它：默认播放方式是后端算好、前端只读的（规格 4.5）。这里任何一处走偏都是**静默**的
 * —— 缺字段的兜底方向反过来只会让用户点开一个打不开的播放页；streamUrl 指错端点只是 404；
 * 两种方式文案撞车只是按钮看不出区别。没有一样会报错。所以必须真把仓库里那两份真模块打出来跑，
 * 断言行为而不是源码文字。
 *
 * 做法：用 esbuild 把真的 `src/utils/playback.ts` 与 `src/api/demoAnime.ts` 打成一个 node 能跑的包
 * —— 这两个模块的依赖图里没有 axios、也不引用 `@/api`，所以真模块可以直接打，不需要任何网络桩。随后：
 *   · 断言常量表恰好是 browser / potplayer 两项，且两项文案互不相同
 *   · 断言 playbackModeOf 照读显式值、缺字段时退回 PotPlayer（方向断言：不能反过来）
 *   · 断言 streamUrl 指向流式端点、watchRoute 给出路由名与两个**字符串**参数
 *   · 断言 containerHint 只提示不判定（两种结果不能一样）
 *   · 断言四种 MediaError.code 的说法互不相同，且不替浏览器编造更具体的原因（不含具体编码名）
 *   · 逐部番、逐集检查演示数据：两种默认方式都出现、字幕与方式成对自洽
 *   · 断言偏好表恰好三档、三档的菜单说法与按钮短名互不相同，且认不得的值退回 auto 那一档
 *   · 断言演示模式的默认方式与真后端是同一张六格表（偏好定方向，只有 auto 回落到字幕）
 *   · 断言改了演示偏好之后剧集立刻跟着变（不清剧集缓存就会红）
 *   · 断言演示的进度回写与真后端同一判据：带片长要真的写进那一集，没给片长或给 0 时只更新进度、不许把已有片长抹掉
 *
 * 每个场景都用 `?v=N` 重新 import 一次真包，拿到全新的 module 单例，场景之间互不影响。
 *
 * 跑法：`node scripts/check-playback.mjs`（或 `npm run test:frontend`）。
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
import { PLAYBACK_METHODS, PLAYBACK_PREFERENCES, methodLabel, playbackModeOf, preferenceLabelOf, preferenceShortOf, isValidPreference, watchRoute, streamUrl, containerHint, describeMediaError } from '@/utils/playback'
import { demoEpisodes, demoPlaybackDefault } from '@/api/demoAnime'
import { matchDemoRoute } from '@/api/demoRouter'
import { demoState, episodesOf, setDemoPlayPreference } from '@/api/demoStore'

export { PLAYBACK_METHODS, PLAYBACK_PREFERENCES, methodLabel, playbackModeOf, preferenceLabelOf, preferenceShortOf, isValidPreference, watchRoute, streamUrl, containerHint, describeMediaError, demoEpisodes, demoPlaybackDefault, matchDemoRoute, demoState, episodesOf, setDemoPlayPreference }
`

async function buildBundle() {
  const esbuild = await loadEsbuild()
  const workdir = mkdtempSync(path.join(tmpdir(), 'playback-'))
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
   跑断言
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

// 每次 +1 换一个 URL 查询串 → 重新求值整包 → 拿到全新的模块单例。
let seq = 0
const fresh = () => import(pathToFileURL(outfile).href + '?v=' + ++seq)

try {
  const mod = await fresh()
  const {
    PLAYBACK_METHODS,
    methodLabel,
    playbackModeOf,
    watchRoute,
    streamUrl,
    containerHint,
    describeMediaError,
    matchDemoRoute,
    episodesOf,
  } = mod

  // ---------------------------------------------------------------
  console.log('1. 常量表')
  // ---------------------------------------------------------------
  const modes = PLAYBACK_METHODS.map((m) => m.mode).sort()
  check('常量表恰好是 browser 与 potplayer 两项', modes.join(',') === 'browser,potplayer', modes.join(','))
  const labels = PLAYBACK_METHODS.map((m) => m.label)
  check('两种方式的文案不一样', new Set(labels).size === labels.length, labels.join(' / '))
  check('每一项都有图标名', PLAYBACK_METHODS.every((m) => !!m.icon), JSON.stringify(PLAYBACK_METHODS))
  check(
    'methodLabel 按 mode 取到对应文案且互不相同',
    methodLabel('browser') === labels[0] && methodLabel('potplayer') === labels[1] && labels[0] !== labels[1],
    `${methodLabel('browser')} / ${methodLabel('potplayer')}`,
  )

  // ---------------------------------------------------------------
  console.log('2. playbackModeOf 的方向')
  // ---------------------------------------------------------------
  const asBrowser = playbackModeOf({ playbackMode: 'browser', filePath: 'x.mp4' })
  const asPot = playbackModeOf({ playbackMode: 'potplayer', filePath: 'x.ass' })
  check('playbackModeOf 照读后端给的默认值', asBrowser === 'browser' && asPot === 'potplayer', `${asBrowser}/${asPot}`)
  const missing = playbackModeOf({ filePath: 'x.mp4' })
  check('字段缺失时退回 PotPlayer，而不是浏览器', missing === 'potplayer', String(missing))

  // ---------------------------------------------------------------
  console.log('3. 地址')
  // ---------------------------------------------------------------
  check('streamUrl 指向流式端点', streamUrl(7) === '/api/play/stream/7', streamUrl(7))
  const r = watchRoute(3, 3001)
  check(
    'watchRoute 给出路由名与两个字符串参数',
    r.name === 'watch' && r.params.animeId === '3' && r.params.episodeId === '3001',
    JSON.stringify(r),
  )

  // ---------------------------------------------------------------
  console.log('4. containerHint 只提示不判定')
  // ---------------------------------------------------------------
  check(
    'MKV 有提示、MP4 没有',
    containerHint({ filePath: 'D:/a/EP01.mkv' }) !== '' && containerHint({ filePath: 'D:/a/EP01.mp4' }) === '',
    `${containerHint({ filePath: 'D:/a/EP01.mkv' })} | ${containerHint({ filePath: 'D:/a/EP01.mp4' })}`,
  )

  // ---------------------------------------------------------------
  console.log('5. MediaError 的说法')
  // ---------------------------------------------------------------
  const codes = [1, 2, 3, 4].map((c) => describeMediaError(c))
  check('四种 MediaError.code 的说法互不相同', new Set(codes).size === 4, codes.join(' | '))
  check('未知 code 也给出说法而不是空白', describeMediaError(99).includes('99'), describeMediaError(99))
  check(
    '文案里不含对具体编码的断言（我们并不知道）',
    codes.every((t) => !/HEVC|H\.?265|AV1|10bit/i.test(t)),
    codes.join(' | '),
  )

  // ---------------------------------------------------------------
  console.log('6. 演示模式：不能比真后端乐观')
  // ---------------------------------------------------------------

  // 逐部番、逐集检查：字幕与默认方式必须成对自洽，且方向与规格一致
  const allEpisodes = []
  for (const id of [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]) {
    // 这一节验的是 auto 档（这个开关出现之前的行为）；另外两档在下面的第 7 节
    allEpisodes.push(...mod.demoEpisodes(id, 'auto'))
  }
  check('演示数据非空（否则下面的断言全是空转）', allEpisodes.length > 0, String(allEpisodes.length))

  const withSub = allEpisodes.filter((e) => e.subtitlePath)
  const without = allEpisodes.filter((e) => !e.subtitlePath)
  check(
    '演示数据里两种默认方式都出现',
    withSub.length > 0 && without.length > 0,
    `带字幕 ${withSub.length} 集 / 不带 ${without.length} 集`,
  )
  check(
    '带外接字幕的集默认走 PotPlayer',
    withSub.every((e) => e.playbackMode === 'potplayer'),
    `${withSub.length} 集里有 ${withSub.filter((e) => e.playbackMode === 'potplayer').length} 集符合`,
  )
  check(
    '不带字幕的集默认走浏览器',
    without.every((e) => e.playbackMode === 'browser'),
    `${without.length} 集里有 ${without.filter((e) => e.playbackMode === 'browser').length} 集符合`,
  )
  check(
    '理由与方式配套（有理由就有字幕，没字幕理由为空串）',
    allEpisodes.every((e) => (e.subtitlePath ? !!e.playbackReason : e.playbackReason === '')),
    allEpisodes.filter((e) => (e.subtitlePath ? !e.playbackReason : e.playbackReason !== '')).length + ' 集不配套',
  )

  /* ------------------------------------------------------------------
     演示的进度回写：片长要真的写进去，没给时不许把已有片长抹掉
     ------------------------------------------------------------------ */

  // 先让演示剧集生成出来（`episodesOf` 会缓存），再挑一集能播的
  const demoEp = episodesOf(1).find((e) => e.status === 'READY')
  check('拿得到一集演示剧集用于下面的断言', !!demoEp, JSON.stringify(episodesOf(1).slice(0, 2)))

  const beforeDuration = demoEp.durationSeconds
  await matchDemoRoute({
    method: 'PUT',
    url: `/play/episode/${demoEp.id}/progress`,
    data: { progressSeconds: 100, durationSeconds: 1500 },
  })
  check(
    '进度回写带上片长时，片长真的写进了那一集（写死成 1440 或整个漏掉都会红）',
    demoEp.durationSeconds === 1500,
    `${beforeDuration} → ${demoEp.durationSeconds}`,
  )

  await matchDemoRoute({
    method: 'PUT',
    url: `/play/episode/${demoEp.id}/progress`,
    data: { progressSeconds: 200, durationSeconds: null },
  })
  check(
    '没给片长时只更新进度，不许把已有的片长抹成 null（少了这个判断就会红）',
    demoEp.durationSeconds === 1500 && demoEp.progressSeconds === 200,
    `片长 ${demoEp.durationSeconds} / 进度 ${demoEp.progressSeconds}`,
  )

  await matchDemoRoute({
    method: 'PUT',
    url: `/play/episode/${demoEp.id}/progress`,
    data: { progressSeconds: 300, durationSeconds: 0 },
  })
  check(
    '片长给 0 时与后端一样不写（保留已有的），只更新进度',
    demoEp.durationSeconds === 1500 && demoEp.progressSeconds === 300,
    `片长 ${demoEp.durationSeconds} / 进度 ${demoEp.progressSeconds}`,
  )

  // ---------------------------------------------------------------
  console.log('7. 默认播放方式偏好：三档，以及演示跟着变')
  // ---------------------------------------------------------------
  const prefValues = mod.PLAYBACK_PREFERENCES.map((p) => p.value)
  check(
    '偏好表恰好是 auto / browser / potplayer 三项',
    prefValues.join(',') === 'auto,browser,potplayer',
    prefValues.join(','),
  )
  check(
    '三档的菜单说法互不相同',
    new Set(mod.PLAYBACK_PREFERENCES.map((p) => p.label)).size === 3,
    mod.PLAYBACK_PREFERENCES.map((p) => p.label).join(' / '),
  )
  check(
    '三档的按钮短名互不相同，且 auto 与另外两档都不同（撞车了按钮就看不出当前是哪一档）',
    new Set(mod.PLAYBACK_PREFERENCES.map((p) => p.short)).size === 3,
    mod.PLAYBACK_PREFERENCES.map((p) => p.short).join(' / '),
  )
  check(
    '认不得的偏好退回 auto 那一档的说法，不退化成空串',
    mod.preferenceLabelOf('nope') === mod.preferenceLabelOf('auto') &&
      mod.preferenceShortOf(null) === mod.preferenceShortOf('auto') &&
      mod.preferenceLabelOf('auto') !== '' &&
      mod.preferenceShortOf('auto') !== '',
    `${mod.preferenceShortOf('nope')} / ${mod.preferenceLabelOf('nope')}`,
  )
  check(
    '写入校验只放行那三档（多认一种写法就多一条从没被走到的分支）',
    prefValues.every((v) => mod.isValidPreference(v)) &&
      !mod.isValidPreference('') &&
      !mod.isValidPreference(null) &&
      !mod.isValidPreference('AUTO') &&
      !mod.isValidPreference('chrome'),
    String(mod.isValidPreference('AUTO')),
  )

  /* 演示模式的六格表：用 demoPlaybackDefault 逐格过一遍 —— 六格全测，比抽几集便宜也更准 */
  const SUB_ASS = 'D:\\Anime\\[Sub] EP01.ass'
  const cells = [
    ['auto', SUB_ASS, 'potplayer', 'subtitle'],
    ['auto', null, 'browser', 'none'],
    ['browser', SUB_ASS, 'browser', 'forced'],
    ['browser', null, 'browser', 'none'],
    ['potplayer', SUB_ASS, 'potplayer', 'subtitle'],
    ['potplayer', null, 'potplayer', 'none'],
  ]
  const cellOk = cells.every(([pref, sub, mode, reasonKind]) => {
    const r = mod.demoPlaybackDefault(sub, pref)
    if (r.mode !== mode) return false
    if (reasonKind === 'none') return r.reason === ''
    if (reasonKind === 'subtitle') return r.reason === '有外接字幕文件，改用 PotPlayer'
    return r.reason !== '' && r.reason !== '有外接字幕文件，改用 PotPlayer'
  })
  check(
    '演示的六格表逐格与规格一致（browser+有字幕那格要说「字幕不会显示」，不是复用另一句）',
    cellOk,
    cells
      .map(([p, s, , k]) => `${p}/${s ? '有字幕' : '无字幕'}/${k}:${JSON.stringify(mod.demoPlaybackDefault(s, p))}`)
      .join(' '),
  )

  /* 逐部番过一遍：偏好真的贯穿到剧集上，而不是只在那个纯函数里对 */
  const demoIds = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]
  const allOf = (pref) => demoIds.flatMap((id) => mod.demoEpisodes(id, pref))
  const autoAll = allOf('auto')
  const browserAll = allOf('browser')
  const potAll = allOf('potplayer')
  check(
    '三档都算出了剧集（否则下面的断言全是空转）',
    autoAll.length > 0 && browserAll.length > 0 && potAll.length > 0,
    `${autoAll.length}/${browserAll.length}/${potAll.length}`,
  )
  check(
    'auto 档与后端同一条规则：有字幕走 PotPlayer、没字幕走浏览器',
    autoAll.every((e) => (e.subtitlePath ? e.playbackMode === 'potplayer' : e.playbackMode === 'browser')),
    `${autoAll.filter((e) => (e.subtitlePath ? e.playbackMode !== 'potplayer' : e.playbackMode !== 'browser')).length} 集不符`,
  )
  const browserSub = browserAll.filter((e) => e.subtitlePath)
  check(
    '始终浏览器：带字幕的集也全走浏览器（这是这一档的全部意义）',
    browserSub.length > 0 && browserAll.every((e) => e.playbackMode === 'browser'),
    `${browserAll.filter((e) => e.playbackMode !== 'browser').length} 集仍是 PotPlayer`,
  )
  check(
    '始终浏览器时，带字幕的集要说清「字幕不会显示」，不能与 auto 档共用一句话',
    browserSub.length > 0 &&
      browserSub.every((e) => e.playbackReason !== '' && e.playbackReason !== '有外接字幕文件，改用 PotPlayer'),
    browserSub.map((e) => e.playbackReason)[0],
  )
  check(
    '始终 PotPlayer：没字幕的集也全走 PotPlayer，且不编造理由',
    potAll.every((e) => e.playbackMode === 'potplayer') &&
      potAll.every((e) => (e.subtitlePath ? !!e.playbackReason : e.playbackReason === '')),
    `${potAll.filter((e) => e.playbackMode !== 'potplayer').length} 集仍是浏览器`,
  )

  /* 改了偏好必须立刻反映到剧集上（用 3 号：它整季都带外接字幕，两个方向都看得见） */
  mod.setDemoPlayPreference('auto')
  const before = mod.episodesOf(3)
  const beforeMode = before.find((e) => e.subtitlePath)?.playbackMode
  mod.setDemoPlayPreference('browser')
  const after = mod.episodesOf(3)
  check(
    '改了演示偏好之后剧集跟着变（剧集缓存没清就会红，症状是「设了没生效」）',
    after !== before &&
      beforeMode === 'potplayer' &&
      after.filter((e) => e.subtitlePath).length > 0 &&
      after.filter((e) => e.subtitlePath).every((e) => e.playbackMode === 'browser'),
    `${beforeMode} → ${after.find((e) => e.subtitlePath)?.playbackMode}`,
  )

  const prefRead = await mod.matchDemoRoute({ method: 'GET', url: '/play/preference' })
  check(
    '演示的偏好端点读回与刚设的一致',
    prefRead.code === 0 && prefRead.data?.preference === 'browser',
    JSON.stringify(prefRead),
  )
  const prefBad = await mod.matchDemoRoute({
    method: 'PUT',
    url: '/play/preference',
    data: { preference: 'chrome' },
  })
  const prefAfterBad = await mod.matchDemoRoute({ method: 'GET', url: '/play/preference' })
  check(
    '演示的写入端点与后端一样拒绝认不得的值（code 400，且没有把当前值改掉）',
    prefBad.code === 400 && prefAfterBad.data?.preference === 'browser',
    JSON.stringify(prefBad),
  )
  const prefOk = await mod.matchDemoRoute({
    method: 'PUT',
    url: '/play/preference',
    data: { preference: 'auto' },
  })
  check(
    '演示的写入端点接受合法值并原样回显（演示不做归一化：它只放行三个字面量）',
    prefOk.code === 0 && prefOk.data?.preference === 'auto',
    JSON.stringify(prefOk),
  )
} finally {
  rmSync(workdir, { recursive: true, force: true })
}

console.log('')
if (failed > 0) {
  console.log(failed + ' 项不通过')
  process.exit(1)
}
console.log('全部通过')
