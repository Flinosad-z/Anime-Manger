package com.smartanime.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * Bangumi /v0/episodes 的单条返回，用于补全集数与播出日期。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class BangumiEpisode implements Serializable {

    private Integer id;

    /** 类型 0=本篇 1=特别篇 2=OP 3=ED … */
    private Integer type;

    /** 集数序号，0 表示未定 */
    private Integer sort;

    /** 原名 */
    private String name;

    /** 中文名 */
    @JsonProperty("name_cn")
    private String nameCn;

    /** 播出日期 */
    private String airdate;

    /** 实际集号，如 1.5 */
    private Double ep;
}
