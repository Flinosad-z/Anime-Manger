package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 确认动作执行完的结果，界面直接把它显示在卡片上。
 */
@Data
public class ConfirmResultDTO implements Serializable {

    private boolean success;

    private String message;

    public static ConfirmResultDTO of(boolean success, String message) {
        ConfirmResultDTO dto = new ConfirmResultDTO();
        dto.setSuccess(success);
        dto.setMessage(message);
        return dto;
    }
}
