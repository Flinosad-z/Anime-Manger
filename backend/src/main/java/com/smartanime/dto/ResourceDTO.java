package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 资源响应对象，对应规格文档 4.3 的 resource 结构。
 *
 * <p>sizeText 由后端算好而不是交给前端：体积单位换算是纯展示逻辑里最容易写歪的一块，
 * 放在一处计算能保证列表、详情、AI 工具的输出完全一致。</p>
 */
@Data
public class ResourceDTO implements Serializable {

    private String infoHash;
    private String title;
    private String subgroup;

    /** 单集集数；合集为 null */
    private BigDecimal episodeNo;

    /** 集数区间，如 01-13 */
    private String episodeRange;

    private String language;
    private String resolution;
    private String format;
    private Long sizeBytes;

    /** 人类可读体积，如 48.5 GB */
    private String sizeText;

    private LocalDateTime publishedAt;
    private String episodeUrl;
    private String torrentUrl;

    /** 该资源是否已经在番剧库中有对应剧集（用于前端标记「已入库」） */
    private Boolean inLibrary;
}
