package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 下载任务响应对象，对应规格文档 4.4 的 downloadTask 结构。
 *
 * <p>downloadedBytes / downloadSpeed / eta / files 这几个字段不落库，每次查询时实时从
 * qBittorrent 取：它们每秒都在变，持久化只会得到一份永远过期的数据。</p>
 */
@Data
public class DownloadTaskDTO implements Serializable {

    private Long id;
    private String torrentHash;
    private String name;
    private Long animeId;

    /** 进度 0~1 */
    private Double progress;

    /** qBittorrent 原始状态码，如 downloading */
    private String state;

    /** 状态中文描述，如「下载中」 */
    private String stateText;

    private Long sizeBytes;
    private Long downloadedBytes;
    private Long downloadSpeed;

    /** 预计剩余秒数 */
    private Long eta;

    private String contentPath;
    private String savePath;

    /** 是否已导入剧集表 */
    private Boolean imported;

    /** 文件列表，仅在单任务详情接口填充 */
    private List<TorrentFileDTO> files;
}
