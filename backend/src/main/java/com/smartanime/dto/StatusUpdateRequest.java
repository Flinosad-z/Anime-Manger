package com.smartanime.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * 更新观看状态的请求体，对应 PATCH /api/animes/{id}/status。
 */
@Data
public class StatusUpdateRequest implements Serializable {

    @NotBlank(message = "不能为空")
    private String status;
}
