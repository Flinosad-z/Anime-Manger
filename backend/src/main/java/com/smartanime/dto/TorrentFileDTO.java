package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 种子内的单个文件，用于下载管理页展示文件清单。
 */
@Data
public class TorrentFileDTO implements Serializable {

    /** 种子内相对路径 */
    private String name;

    /** 本地绝对路径（由 content_path 与相对路径拼接得到） */
    private String absolutePath;

    private Long size;

    /** 文件下载进度 0~1 */
    private Double progress;

    /** 是否为视频文件（按扩展名判断） */
    private Boolean video;
}
