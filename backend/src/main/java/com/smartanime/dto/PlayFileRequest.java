package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 直接播放任意文件的请求体，对应 POST /api/play/file。
 */
@Data
public class PlayFileRequest implements Serializable {

    private String filePath;

    /** 可选：起播定位秒数 */
    private Integer seek;

    /** 可选：字幕文件路径。注意这个参数对应的 /sub= 开关尚未实测，目前也没有调用方会传它 */
    private String subtitlePath;
}
