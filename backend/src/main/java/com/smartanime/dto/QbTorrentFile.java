package com.smartanime.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * qBittorrent /api/v2/torrents/files 的单条返回。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class QbTorrentFile implements Serializable {

    private Integer index;

    /** 种子内相对路径 */
    private String name;

    private Long size;

    private Double progress;

    private Integer priority;

    @JsonProperty("is_seed")
    private Boolean isSeed;
}
