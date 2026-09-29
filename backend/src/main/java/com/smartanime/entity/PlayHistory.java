package com.smartanime.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 播放记录实体，对应 schema.sql 的 {@code play_history} 表。
 *
 * <p>只做追加不做更新：episode.progress_seconds 已经承担了「当前进度」的职责，
 * 这张表的价值是时间线上的观看历史，覆盖写会把历史抹掉。</p>
 */
@Data
@TableName("play_history")
public class PlayHistory implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 番剧 */
    private Long animeId;

    /** 剧集 */
    private Long episodeId;

    /** 播放的文件路径 */
    private String filePath;

    /** 播放到的秒数 */
    private Integer progressSec;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime playedAt;
}
