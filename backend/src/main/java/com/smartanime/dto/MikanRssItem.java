package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * mikan RSS 单条 item 的解析结果。
 *
 * <p>infoHash 从 /Home/Episode/{hash} 链接中提取，因为 RSS 本身不含磁力链接，
 * 而链接里的 hash 就是 btih，是全流程唯一的资源标识。</p>
 */
@Data
public class MikanRssItem implements Serializable {

    /** 种子 infoHash（btih） */
    private String infoHash;

    /** 原始标题 */
    private String rawTitle;

    /** 字幕组 */
    private String subgroup;

    /** 中文名 */
    private String titleCn;

    /** 日文名（RSS 标题里通常是「中文名 / 日文名」的形式） */
    private String titleJp;

    /** 单集集数；合集为 null */
    private BigDecimal episodeNo;

    /** 集数区间，如 01-13 */
    private String episodeRange;

    private String language;
    private String resolution;
    private String format;

    /** 精确字节数，优先取 torrent.contentLength，其次 enclosure/@length，最后解析描述里的 "528.39 MB" */
    private Long sizeBytes;

    /** 单集页地址 */
    private String episodeUrl;

    /** .torrent 下载地址 */
    private String torrentUrl;

    private LocalDateTime publishedAt;
}
