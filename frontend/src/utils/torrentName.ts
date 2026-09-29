/* ============================================================
   从种子名里猜番剧名
   ------------------------------------------------------------
   只用于「归类时新建番剧」的预填，不求精确 —— 猜错了用户改一下就行，
   但比让他对着 [7³ACG] 葬送的芙莉莲/Sousou no Frieren S01 | 01-28+SPx11
   [简繁字幕] BDrip 1080p x265 OPUS 2.0 这样的串自己删一遍要省事得多。
   后端有更完整的 MikanTitleParser，但它没暴露成接口，为一句预填加一个端点不值当。
   ============================================================ */

const NOISE = new RegExp(
  [
    // 规格与编码
    'BDRemux', 'BDrip', 'BDRip', 'BluRay', 'Blu-ray', 'WEB-DL', 'WEBRip', 'WEBrip',
    'TVRip', 'HDTV', 'DVDRip', 'HEVC', 'AVC', 'x265', 'x264', 'H\\.?264', 'H\\.?265',
    'AAC', 'FLAC', 'OPUS', 'AC3', 'DTS', '10bit', '8bit', 'Ma10p', 'Hi10P',
    '简繁字幕', '简日双语', '简繁内封', '简体', '繁体', '简繁', '日语', '中字', '合集',
  ].join('|'),
  'gi',
)

export interface GuessedTitles {
  title: string
  originalTitle: string
}

export function guessAnimeTitles(rawName: string): GuessedTitles {
  if (!rawName) return { title: '', originalTitle: '' }

  let rest = rawName
    .replace(/^【[^】]*】\s*/, '') // 【字幕组】
    .replace(/^\[[^\]]*\]\s*/, '') // [字幕组]
    .replace(/\[[^\]]*\]/g, ' ') // 其余方括号分组（语言/分辨率/集数区间）

  // 「中文名 / 日文名」的写法：前半当标题，后半当原名。注意有无空格都要能切
  const slash = rest.search(/\s*[/|｜]\s*/)
  let originalTitle = ''
  if (slash >= 0) {
    const right = rest.slice(slash).replace(/^\s*[/|｜]\s*/, '')
    originalTitle = right.replace(NOISE, ' ')
    rest = rest.slice(0, slash)
  }

  const cleanup = (text: string) =>
    text
      .replace(NOISE, ' ')
      .replace(/\b(2160|1080|720|480)[pP]\b/g, ' ')
      .replace(/\b[Ss]\d{1,2}\b/g, ' ') // S01
      .replace(/\b\d{1,3}\s*[-~]\s*\d{1,3}\b/g, ' ') // 01-28
      .replace(/\b\d{1,3}(\s*\+\s*SP\w*)?\b/gi, ' ') // 落单的集数
      .replace(/[\s._\-]+/g, ' ')
      .trim()

  return { title: cleanup(rest), originalTitle: cleanup(originalTitle) }
}
