package com.smartanime.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 归类的请求体，对应 {@code POST /api/downloads/{hash}/classify}。
 *
 * <p>就是把一个「下完了但没归属」的任务指到某部番剧下。番剧不存在时会返回 404，
 * 而不是默默写一个悬空的 animeId —— 后者会让剧集表里出现查不到番剧的记录。</p>
 */
@Data
public class ClassifyRequest implements Serializable {

    @NotNull(message = "不能为空")
    private Long animeId;
}
