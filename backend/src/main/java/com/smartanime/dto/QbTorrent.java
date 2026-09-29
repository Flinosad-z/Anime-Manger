package com.smartanime.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * qBittorrent /api/v2/torrents/info 的单条返回。
 *
 * <p>字段名与 qBittorrent 的 snake_case 不一致的地方用 @JsonProperty 显式映射，
 * 并统一打开 ignoreUnknown：qBittorrent 每个大版本都会往 info 里加字段
 * （5.0.0 就新增了 isPrivate），开忽略才能让旧代码继续跑。</p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class QbTorrent implements Serializable {

    private String hash;
    private String name;

    /** 进度 0~1 */
    private Double progress;

    private String state;

    /** 总字节数 */
    private Long size;

    @JsonProperty("save_path")
    private String savePath;

    /** 单文件是文件绝对路径，多文件是根目录——定位视频文件的首选字段 */
    @JsonProperty("content_path")
    private String contentPath;

    /** 下载速度 字节/秒 */
    @JsonProperty("dlspeed")
    private Long dlSpeed;

    /** 预计剩余秒数 */
    private Long eta;

    @JsonProperty("completion_on")
    private Long completionOn;

    @JsonProperty("downloaded")
    private Long downloaded;
}
