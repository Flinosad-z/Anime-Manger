package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 「同步入库 / 归类入库」的结果，对应 {@code POST /api/downloads/{hash}/sync} 与
 * {@code POST /api/downloads/{hash}/classify}。
 *
 * <p><b>为什么不复用 {@link DownloadTaskDTO}：</b>那两个接口原本返回任务对象，
 * 于是「这次到底登记了几集」完全没有出口 —— 前端只能自己写一句
 * 「已同步到剧集表」当兜底，哪怕后端一集都没入库也照样这么报。</p>
 *
 * <p><b>为什么集数叫 {@code importedEpisodes} 而不是 {@code imported}：</b>
 * {@link DownloadTaskDTO} 里已经有一个 boolean 的 {@code imported}（是否已入库过）。
 * 两个同名不同义的字段放在一起，前端很容易又一次把「是否」当成「几个」——
 * 这正是这个项目反复踩的那个坑，所以这里刻意换个名字。</p>
 */
@Data
public class ImportResultDTO implements Serializable {

    /** 种子 infoHash */
    private String torrentHash;

    /** 本次操作后的关联番剧；未归类时为 null */
    private Long animeId;

    /** 番剧标题，用于把提示写成「已登记 12 集到《葬送的芙莉莲》」 */
    private String animeTitle;

    /** 本次真正登记/更新的剧集数。跳过时为 0，且不为 null —— 前端直接拿它做展示 */
    private Integer importedEpisodes;

    /** true 表示这次什么都没登记（原因见 message），前端据此决定提示的色调 */
    private Boolean skipped;

    /** 一句能照着做的话，包含跳过原因或登记结果 */
    private String message;
}
