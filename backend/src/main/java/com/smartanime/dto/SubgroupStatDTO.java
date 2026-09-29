package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 字幕组分布统计项，用于「发现资源」页的字幕组筛选器。
 *
 * <p>统计口径是「该字幕组在当前搜索结果里命中多少条」，而不是全站总量，
 * 这样筛选器的数字和用户眼前的列表始终对得上。</p>
 */
@Data
public class SubgroupStatDTO implements Serializable {

    private String subgroup;

    /** 命中条数 */
    private Integer count;
}
