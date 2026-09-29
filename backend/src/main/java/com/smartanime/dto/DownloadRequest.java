package com.smartanime.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 提交下载的请求体，对应 POST /api/resources/download。
 */
@Data
public class DownloadRequest implements Serializable {

    @NotBlank(message = "不能为空")
    private String infoHash;

    /** 关联的番剧，可为空（下完再决定归属） */
    private Long animeId;

    /** 单集集数；合集留空 */
    private BigDecimal episodeNo;

    /** 覆盖默认保存路径 */
    private String savePath;
}
