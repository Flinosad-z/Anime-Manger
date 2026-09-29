package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 播放结果响应对象，对应规格文档 4.5 的播放响应结构。
 */
@Data
public class PlayResultDTO implements Serializable {

    private Boolean success;

    /** 实际使用的播放器 exe 路径 */
    private String playerPath;

    /** 被播放的文件路径 */
    private String filePath;

    private String message;
}
