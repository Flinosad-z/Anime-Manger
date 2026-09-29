package com.smartanime.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 新建 / 更新番剧的请求体。
 */
@Data
public class AnimeSaveRequest implements Serializable {

    @NotBlank(message = "不能为空")
    private String title;

    private String originalTitle;
    private Integer bangumiId;
    private Integer mikanBangumiId;
    private String coverUrl;
    private String summary;
    private Integer totalEpisodes;
    private LocalDate airDate;
    private Integer airWeekday;

    /** 观看状态，缺省为 WATCHING */
    private String status;

    private BigDecimal rating;
    private String tags;
}
