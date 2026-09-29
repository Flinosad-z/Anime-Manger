package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 提交下载的响应体，对应规格文档 4.3。
 */
@Data
public class DownloadSubmitDTO implements Serializable {

    private String torrentHash;

    /** 落库后的下载任务主键 */
    private Long taskId;

    private String message;
}
