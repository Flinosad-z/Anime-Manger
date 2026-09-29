package com.smartanime.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * Bangumi /v0/subjects/{id} 的返回。
 *
 * <p>只挑项目实际用到的字段，并开 ignoreUnknown：bgm.tv 的条目结构嵌套很深
 * （infobox、images、rating 多套结构），全量建模既没必要也容易随接口调整而失效。</p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class BangumiSubject implements Serializable {

    private Integer id;

    /** 原名（日文） */
    private String name;

    /** 中文名 */
    @JsonProperty("name_cn")
    private String nameCn;

    /** 简介 */
    private String summary;

    /** 放送日期 */
    private String date;

    /** 总集数（部分条目为 0 表示未定） */
    @JsonProperty("eps")
    private Integer eps;

    /** 评分 */
    private Rating rating;

    /** 标签 */
    private List<Tag> tags;

    /** 封面 */
    private Images images;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Rating implements Serializable {
        private Double score;
        private Integer total;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Tag implements Serializable {
        private String name;
        private Integer count;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Images implements Serializable {
        private String large;
        private String common;
        private String medium;
    }
}
