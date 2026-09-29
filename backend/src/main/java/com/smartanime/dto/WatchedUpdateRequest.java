package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 标记剧集已看/未看的请求体，对应 PATCH /api/episodes/{id}/watched。
 *
 * <p>用包装类型 Boolean 而非 boolean：缺失该字段时要能区分「没传」和「传了 false」，
 * 否则前端漏传参数会被静默当成取消已看。</p>
 */
@Data
public class WatchedUpdateRequest implements Serializable {

    private Boolean watched;

    /** 可选：同时把播放进度写成片长（标记看完时用） */
    private Integer progressSeconds;
}
