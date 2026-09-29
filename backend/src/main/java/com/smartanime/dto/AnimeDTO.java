package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 番剧响应对象，对应规格文档 4.1 的 anime 结构。
 *
 * <p>比实体多出 episodeCount / watchedCount 两个统计字段：前端海报墙要在卡片上直接画进度条，
 * 如果逐个番剧再发一次请求统计，会变成典型的 N+1 查询，所以列表接口一次性聚合返回。</p>
 */
@Data
public class AnimeDTO implements Serializable {

    private Long id;
    private String title;
    private String originalTitle;
    private Integer bangumiId;
    private Integer mikanBangumiId;
    private String coverUrl;
    private String summary;
    private Integer totalEpisodes;
    private LocalDate airDate;
    private Integer airWeekday;
    private String status;
    private BigDecimal rating;
    private String tags;

    /** 已入库的剧集数量 */
    private Integer episodeCount;

    /** 已看完的剧集数量 */
    private Integer watchedCount;

    private LocalDateTime createdAt;
}
