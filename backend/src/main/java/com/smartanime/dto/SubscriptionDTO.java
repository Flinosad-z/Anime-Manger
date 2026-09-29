package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 订阅响应对象，对应规格文档 4.6 的 subscription 结构。
 *
 * <p>对外字段名用 lastSeenHash（与规格一致），库内列名是 last_seen_infohash，
 * 映射发生在 Service 层，不让数据库命名细节泄漏到接口契约里。</p>
 *
 * <p>{@code animeTitle} 与 {@code subgroupName} 是**给列表页显示用的**，
 * 不参与任何过滤逻辑。它们对应前端 {@code SubscriptionCard} 的两个显示位：
 * 没有它们，订阅列表会退化成「番剧 #3」「全部字幕组」——
 * 后者在订阅了具体字幕组时还是错的。</p>
 */
@Data
public class SubscriptionDTO implements Serializable {

    private Long id;
    private Long animeId;

    /** 关联番剧的标题，由 anime 表本地查出 */
    private String animeTitle;

    private Integer mikanBangumiId;
    private Integer subgroupId;

    /** 字幕组名称，保存订阅时解析落库；解析不到时为 null */
    private String subgroupName;
    private String keyword;
    private String resolutionPrefer;
    private String languagePrefer;
    private Boolean autoDownload;
    private Boolean enabled;
    private LocalDateTime lastCheckAt;
    private String lastSeenHash;
}
