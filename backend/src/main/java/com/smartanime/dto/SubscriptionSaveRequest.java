package com.smartanime.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 新建 / 更新订阅的请求体，对应规格文档 4.6。
 */
@Data
public class SubscriptionSaveRequest implements Serializable {

    private Long animeId;

    /** mikan 番组 ID，必填：订阅的最小粒度就是「某个番组的 RSS」 */
    @NotNull(message = "不能为空")
    private Integer mikanBangumiId;

    /** 字幕组 ID，为空表示订阅全部字幕组 */
    private Integer subgroupId;

    /** 标题关键词，逗号分隔，任一命中即通过 */
    private String keyword;

    private String resolutionPrefer;
    private String languagePrefer;
    private Boolean autoDownload;
    private Boolean enabled;
}
