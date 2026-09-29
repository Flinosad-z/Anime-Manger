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
 * 剧集实体，对应 schema.sql 的 {@code episode} 表。
 *
 * <p>episodeNo 用 BigDecimal 而非 Integer：番剧存在 12.5 话、0.5 话这类特殊集，
 * 用整数会直接丢失信息。</p>
 */
@Data
@TableName("episode")
public class Episode implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属番剧 */
    private Long animeId;

    /** 集数，支持 12.5 这类特殊集 */
    private BigDecimal episodeNo;

    /** 集标题 */
    private String title;

    /** 本地视频文件绝对路径 */
    private String filePath;

    /** 字幕文件路径 */
    private String subtitlePath;

    /** 文件字节数 */
    private Long fileSize;

    /** 时长（秒） */
    private Integer durationSeconds;

    /** 来源种子 infoHash */
    private String torrentHash;

    /** 状态 MISSING/DOWNLOADING/READY/ERROR */
    private String status;

    /** 是否已看完 */
    private Boolean watched;

    /** 播放进度（秒），用于续播 */
    private Integer progressSeconds;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
