package com.smartanime.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 番剧主表实体，对应 schema.sql 的 {@code anime} 表。
 *
 * <p>字段全驼峰、依赖 map-underscore-to-camel-case 映射到下划线列，
 * 只有 {@code originalTitle} 这种「一个单词的名词 + 后缀」会被自动映射正确，
 * 因此不需要逐个写 @TableField。</p>
 */
@Data
@TableName("anime")
public class Anime implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 中文名 */
    private String title;

    /** 原名 / 日文名 */
    private String originalTitle;

    /** Bangumi 条目 ID */
    private Integer bangumiId;

    /** mikan 番组 ID */
    private Integer mikanBangumiId;

    /** 封面图 URL */
    private String coverUrl;

    /** 简介 */
    private String summary;

    /** 总集数 */
    private Integer totalEpisodes;

    /** 放送开始日期 */
    private LocalDate airDate;

    /** 放送星期 1=周一 … 7=周日 */
    private Integer airWeekday;

    /** 观看状态 WATCHING/COMPLETED/PAUSED/DROPPED/PLANNED */
    private String status;

    /** Bangumi 评分 */
    private BigDecimal rating;

    /** 标签，逗号分隔 */
    private String tags;

    /** 逻辑删除标记，MyBatis-Plus 会自动给查询追加 deleted = 0 */
    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
