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
}
