package com.smartanime.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 候选资源实体，对应 schema.sql 的 {@code resource} 表。
 *
 * <p>类名没有直接用 Resource，是为了不和 Spring 的 {@code org.springframework.core.io.Resource} 撞名——
 * 同文件里同时 import 两者会让代码非常难读，所以用 @TableName 显式指定表名。</p>
 */
@Data
@TableName("resource")
public class ResourceItem implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 种子 infoHash（btih） */
    private String infohash;

    /** 关联番剧，可为空 */
    private Long animeId;

    /** 资源原始标题 */
    private String title;

    /** 字幕组 */
    private String subgroup;

    /** 单集集数；合集为 NULL */
    private BigDecimal episodeNo;

    /** 集数区间，如 01-13 */
    private String episodeRange;

    /** 语言 简体/繁体/简繁/日语等 */
    private String language;

    /** 分辨率 1080p/2160p 等 */
    private String resolution;

    /** 格式 BDrip/MP4/MKV 等 */
    private String format;

    /** 文件字节数 */
    private Long sizeBytes;

    /** 磁力链接（按需抓取后回填） */
    private String magnet;

    /** .torrent 下载地址 */
    private String torrentUrl;

    /** mikan 单集页地址 */
    private String episodeUrl;

    /** 发布时间 */
    private LocalDateTime publishedAt;

    /** 来源 MIKAN/RSS/MANUAL */
    private String source;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
