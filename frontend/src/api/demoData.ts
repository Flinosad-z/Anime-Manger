/**
 * 演示数据的统一出口。
 * 真实实现按主题拆在 demoAnime / demoResource / demoSystem 里，
 * 这里只做转发，调用方不必关心具体文件。
 */

export { demoAnimes, demoEpisodes } from './demoAnime'
export { demoDownloads, demoResources, demoSubscriptions } from './demoResource'
export { demoHealth } from './demoSystem'
