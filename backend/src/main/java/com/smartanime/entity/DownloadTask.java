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
 * 下载任务实体，对应 schema.sql 的 {@code download_task} 表。
 *
 * <p>progress 用 BigDecimal 是为了和 DECIMAL(5,4) 精确对齐，避免 double 反复读写后
 * 出现 0.6199999 这类脏值；qBittorrent 返回的 0~1 浮点直接按 4 位小数落库。</p>
 */
@Data
@TableName("download_task")
public class DownloadTask implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 种子 infoHash */
    private String infohash;

    /** 关联番剧 */
    private Long animeId;

    /** 来源候选资源 */
    private Long resourceId;

    /** 种子名称 */
    private String name;

    /** qBittorrent 保存目录 */
    private String savePath;

    /** 下载内容路径（单文件为文件，多文件为根目录） */
    private String contentPath;

    /** 总字节数 */
    private Long sizeBytes;

    /** qBittorrent 原始状态 */
    private String state;

    /** 进度 0~1 */
    private BigDecimal progress;

    /** 是否已导入剧集表 0/1 */
    private Boolean imported;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
