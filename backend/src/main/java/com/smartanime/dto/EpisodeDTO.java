package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 剧集响应对象，对应规格文档 4.2 的 episode 结构。
 */
@Data
public class EpisodeDTO implements Serializable {

    private Long id;
    private Long animeId;

    /** 集数，保留一位小数以支持 12.5 这类特殊集 */
    private BigDecimal episodeNo;

    private String title;
    private String filePath;
    private String subtitlePath;
    private Long fileSize;
    private String torrentHash;

    /** MISSING / DOWNLOADING / READY / ERROR */
    private String status;

    private Boolean watched;
    private Integer progressSeconds;
    private Integer durationSeconds;

    /**
     * 默认播放方式：browser 或 potplayer。
     *
     * <p>由后端算（规格 4.5），前端只读不算 —— 判定规则一旦有两处实现就会走偏。</p>
     */
    private String playbackMode;

    /** 为什么是这个默认；没有特别理由时为空串 */
    private String playbackReason;
}
