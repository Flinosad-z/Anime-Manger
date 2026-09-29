package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * mikan 番剧详情页（/Home/Bangumi/{id}）的解析结果。
 *
 * <p>刻意不包含日文名 / 简介 / 总集数——规格已实测确认 mikan 页面没有这三项，
 * 它们只能由 Bangumi API 补充，所以字段设计上就不留空位，避免调用方误以为能拿到。</p>
 */
@Data
public class MikanBangumiDetail implements Serializable {

    /** mikan 番组 ID */
    private Integer bangumiId;

    /** 中文名 */
    private String title;

    /** 封面图 URL */
    private String coverUrl;

    /** 放送星期 1=周一 … 7=周日 */
    private Integer airWeekday;

    /** 放送开始日期 */
    private LocalDate airDate;

    /** 关联的 bgm.tv 条目 ID，页面里带链接时才有 */
    private Integer bangumiIdOnBgm;

    /** 字幕组列表 */
    private List<MikanSubgroup> subgroups = new ArrayList<>();

    /** 字幕组条目 */
    @Data
    public static class MikanSubgroup implements Serializable {
        private Integer subgroupId;
        private String name;
    }
}
