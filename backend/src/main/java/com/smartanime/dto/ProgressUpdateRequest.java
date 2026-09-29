package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 记录播放进度的请求体，对应 PUT /api/play/episode/{id}/progress。
 */
@Data
public class ProgressUpdateRequest implements Serializable {

    private Integer progressSeconds;

    /** 可选：片长，用于判断是否已看完（进度达到片长 95% 视为看完） */
    private Integer durationSeconds;
}
