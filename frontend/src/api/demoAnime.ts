import type { Anime, Episode, PlaybackMode, PlaybackPreference } from './types'

/* ============================================================
   演示番剧与剧集（后端未就绪时使用）
   封面故意留空：由海报组件的「排版式兜底封面」渲染，
   既避免外链加载失败，也保证离线可看。
   ============================================================ */

export const demoAnimes: Anime[] = [
  {
    id: 1,
    title: '葬送的芙莉莲',
    originalTitle: '葬送のフリーレン',
    bangumiId: 400602,
    mikanBangumiId: 3129,
    coverUrl: null,
    summary:
      '勇者一行讨伐魔王后，精灵魔法使芙莉莲独自踏上漫长的旅途。千年寿命让她重新理解「人」的时间——那些对她只是一瞬的相遇，对人类却是一生。',
    totalEpisodes: 28,
    airDate: '2023-09-29',
    airWeekday: 5,
    status: 'WATCHING',
    rating: 8.9,
    tags: '奇幻,冒险',
    episodeCount: 28,
    watchedCount: 12,
  },
  {
    id: 2,
    title: '关于我转生变成史莱姆这档事',
    originalTitle: '転生したらスライムだった件',
    bangumiId: 246605,
    mikanBangumiId: 1520,
    coverUrl: null,
    summary: '被随机杀人魔刺杀的上班族，转生到异世界成为史莱姆。凭借「捕食者」与「大贤者」两项独有技能，他在洞窟里结识了封印已久的暴风龙。',
    totalEpisodes: 24,
    airDate: '2018-10-02',
    airWeekday: 2,
    status: 'COMPLETED',
    rating: 7.6,
    tags: '奇幻,异世界',
    episodeCount: 24,
    watchedCount: 24,
  },
  {
    id: 3,
    title: '孤独摇滚！',
    originalTitle: 'ぼっち・ざ・ろっく！',
    bangumiId: 366478,
    mikanBangumiId: 2841,
    coverUrl: null,
    summary: '极度社恐的吉他手后藤一里，被拉进「结束乐队」。练了三年吉他却没交过一个朋友的天才少女，第一次站在了舞台上。',
    totalEpisodes: 12,
    airDate: '2022-10-09',
    airWeekday: 7,
    status: 'COMPLETED',
    rating: 8.4,
    tags: '音乐,日常,喜剧',
    episodeCount: 12,
    watchedCount: 12,
  },
  {
    id: 4,
    title: '赛博朋克：边缘行者',
    originalTitle: 'Cyberpunk: Edgerunners',
    bangumiId: 355113,
    mikanBangumiId: 2705,
    coverUrl: null,
    summary: '在崇尚科技与身体改造的夜之城，一个街头少年为了活下去成为雇佣兵「边缘行者」。',
    totalEpisodes: 10,
    airDate: '2022-09-13',
    airWeekday: 2,
    status: 'WATCHING',
    rating: 8.5,
    tags: '科幻,动作',
    episodeCount: 10,
    watchedCount: 4,
  },
  {
    id: 5,
    title: '来自深渊',
    originalTitle: 'メイドインアビス',
    bangumiId: 204316,
    mikanBangumiId: 1211,
    coverUrl: null,
    summary: '深不见底的巨洞「阿比斯」周围建起了城镇。少女莉可与机器人雷格向深渊之下出发，寻找母亲留下的痕迹。',
    totalEpisodes: 13,
    airDate: '2017-07-07',
    airWeekday: 5,
    status: 'PAUSED',
    rating: 8.6,
    tags: '奇幻,冒险',
    episodeCount: 13,
    watchedCount: 7,
  },
  {
    id: 6,
    title: '夏日重现',
    originalTitle: 'サマータイムレンダ',
    bangumiId: 357720,
    mikanBangumiId: 2763,
    coverUrl: null,
    summary: '为了吊唁青梅竹马，网代慎平回到了故乡小岛。葬礼之后，岛上开始出现「影子」，而他也一次次回到同一个夏天。',
    totalEpisodes: 25,
    airDate: '2022-04-15',
    airWeekday: 5,
    status: 'WATCHING',
    rating: 8.2,
    tags: '悬疑,推理',
    episodeCount: 25,
    watchedCount: 18,
  },
  {
    id: 7,
    title: '别当欧尼酱了！',
    originalTitle: 'お兄ちゃんはおしまい！',
    bangumiId: 385277,
    mikanBangumiId: 2988,
    coverUrl: null,
    summary: '家里蹲的哥哥被妹妹灌下奇怪药物，一觉醒来变成了女孩子。',
    totalEpisodes: 12,
    airDate: '2023-01-05',
    airWeekday: 4,
    status: 'PLANNED',
    rating: 7.4,
    tags: '喜剧,日常',
    episodeCount: 0,
    watchedCount: 0,
  },
  {
    id: 8,
    title: '进击的巨人 最终季',
    originalTitle: '進撃の巨人 The Final Season',
    bangumiId: 285843,
    mikanBangumiId: 1899,
    coverUrl: null,
    summary: '海的另一边是敌人。艾伦越过海峡，走向他早已看见的结局。',
    totalEpisodes: 28,
    airDate: '2020-12-07',
    airWeekday: 1,
    status: 'DROPPED',
    rating: 8.8,
    tags: '动作,剧情',
    episodeCount: 28,
    watchedCount: 9,
  },
  {
    id: 9,
    title: '魔法少女小圆',
    originalTitle: '魔法少女まどか☆マギカ',
    bangumiId: 22384,
    mikanBangumiId: 402,
    coverUrl: null,
    summary: '只要许下一个愿望，就能成为魔法少女——但这份契约的代价，远不止灵魂。',
    totalEpisodes: 12,
    airDate: '2011-01-07',
    airWeekday: 5,
    status: 'COMPLETED',
    rating: 8.7,
    tags: '奇幻,剧情',
    episodeCount: 12,
    watchedCount: 12,
  },
  {
    id: 10,
    title: '灵能百分百 第三季',
    originalTitle: 'モブサイコ100 III',
    bangumiId: 373322,
    mikanBangumiId: 2901,
    coverUrl: null,
    summary: '拥有强大超能力却极度平凡的少年影山茂夫，仍在学习如何与自己的情绪相处。',
    totalEpisodes: 12,
    airDate: '2022-10-06',
    airWeekday: 5,
    status: 'WATCHING',
    rating: 8.3,
    tags: '动作,喜剧',
    episodeCount: 12,
    watchedCount: 2,
  },
  {
    id: 11,
    title: '冰海战记',
    originalTitle: 'ヴィンランド・サガ',
    bangumiId: 273806,
    mikanBangumiId: 1655,
    coverUrl: null,
    summary: '为了复仇而活下去的少年托尔芬，在维京人的时代里一步步走向真正的战士。',
    totalEpisodes: 24,
    airDate: '2019-07-08',
    airWeekday: 2,
    status: 'COMPLETED',
    rating: 8.8,
    tags: '历史,剧情',
    episodeCount: 24,
    watchedCount: 24,
  },
  {
    id: 12,
    title: 'SPY×FAMILY 间谍过家家',
    originalTitle: 'SPY×FAMILY',
    bangumiId: 348648,
    mikanBangumiId: 2620,
    coverUrl: null,
    summary: '间谍、杀手与超能力少女组成了一个各怀秘密的家庭，为了任务与世界和平，他们必须先演好一家人。',
    totalEpisodes: 25,
    airDate: '2022-04-09',
    airWeekday: 7,
    status: 'WATCHING',
    rating: 7.9,
    tags: '喜剧,日常,动作',
    episodeCount: 25,
    watchedCount: 15,
  },
]

/** 演示剧集的文件路径主干（目录 + 文件名，不带扩展名）：字幕与视频共用同一条主干 */
function demoEpisodeBase(anime: Anime, no: number): string {
  return `D:\\Anime\\${anime.title}\\[Sub] ${anime.originalTitle ?? anime.title} - ${String(no).padStart(2, '0')}`
}

/**
 * 演示数据里的外接字幕。
 *
 * **必须两种都有**：如果每一集都没字幕，演示模式就永远只演示「浏览器播放」那一条路，
 * 而真实库里带外接字幕的集默认是走 PotPlayer 的 —— 那是两套说法，
 * 也正好是最该让人看见的那条分流规则被藏起来了。
 *
 * 规则本身与后端 `PlaybackDefault` 同源（偏好三态定方向，只有 auto 才回落到字幕）。
 * 演示模式没有后端可问，这条规则只能在这里再写一遍 —— 守卫 check-playback.mjs 把前端这一份钉在规格上；后端那一份靠它自己的测试。
 */
function demoSubtitlePath(anime: Anime, no: number, status: Episode['status']): string | null {
  if (status !== 'READY') return null
  // 让能被 3 整除的几部番（3、6、9、12）当成「整季都带了外接字幕」，其余一部都不带
  if (anime.id % 3 !== 0) return null
  return demoEpisodeBase(anime, no) + '.ass'
}

/**
 * 演示模式下的默认方式判定 —— 与后端 `PlaybackDefault` **同一张六格表**（规格 4.5）。
 *
 * 演示模式没有后端可问，这条规则只能在这里再写一遍：偏好定方向，只有 auto 才回落到
 * 「有外接字幕走 PotPlayer」。两边走偏由 `scripts/check-playback.mjs` 盯着。
 */
export function demoPlaybackDefault(
  subtitlePath: string | null,
  preference: PlaybackPreference,
): { mode: PlaybackMode; reason: string } {
  const hasSubtitle = !!subtitlePath
  const subtitleReason = hasSubtitle ? '有外接字幕文件，改用 PotPlayer' : ''

  if (preference === 'browser') {
    // 六格里唯一「你设的东西让你少了个功能」的一格，必须说出来
    return {
      mode: 'browser',
      reason: hasSubtitle ? '你的默认播放方式是浏览器，这一集的外接字幕不会显示' : '',
    }
  }
  if (preference === 'potplayer') {
    return { mode: 'potplayer', reason: subtitleReason }
  }
  // auto（以及任何认不得的值）：有没有外接字幕决定方向 —— 这个开关出现之前的行为
  return hasSubtitle
    ? { mode: 'potplayer', reason: subtitleReason }
    : { mode: 'browser', reason: '' }
}

/**
 * 依据番剧生成一套自洽的剧集数据：已看的是 READY，下一集正在下载，其余缺失。
 *
 * `preference` **不给默认值**：漏传时必须是个编译错误。给了默认值，漏传的表现就是
 * 「偏好设了但界面没变」——一个静默且极难查的症状。
 */
export function demoEpisodes(animeId: number, preference: PlaybackPreference): Episode[] {
  const anime = demoAnimes.find((a) => a.id === animeId)
  if (!anime || !anime.totalEpisodes) return []
  const total = anime.totalEpisodes
  const covered = Math.floor((anime.watchedCount ?? 0) * 1.0) + 2

  return Array.from({ length: total }, (_, i) => {
    const no = i + 1
    const watched = no <= (anime.watchedCount ?? 0)
    let status: Episode['status'] = 'MISSING'
    if (no <= covered) status = 'READY'
    else if (no === covered + 1) status = 'DOWNLOADING'
    const subtitlePath = demoSubtitlePath(anime, no, status)
    const playback = demoPlaybackDefault(subtitlePath, preference)
    return {
      id: animeId * 1000 + no,
      animeId,
      episodeNo: no,
      title: `第${no}话`,
      filePath:
        status === 'READY'
          ? demoEpisodeBase(anime, no) + '.mkv'
          : null,
      subtitlePath,
      // 按与后端同一条规则算，不写死成对演示有利的值（规格 4.5）
      playbackMode: playback.mode,
      playbackReason: playback.reason,
      fileSize: status === 'READY' ? 1_073_741_824 + no * 3_145_728 : null,
      torrentHash: '560c4b4e76c9cf06d941e14fc8bacc751b344bfa',
      status,
      watched,
      progressSeconds: watched ? 1440 : no === 1 ? 480 : 0,
      durationSeconds: 1440,
    }
  })
}
