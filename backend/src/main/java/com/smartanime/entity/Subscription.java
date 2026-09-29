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
 * 订阅实体，对应 schema.sql 的 {@code subscription} 表。
 *
 * <p>lastSeenInfohash 保存「上次检查时见过的最新种子」，定时任务据此做增量判断：
 * 只处理比它更新的条目，避免每轮都把历史条目重复下载一遍。</p>
 */
@Data
@TableName("subscription")
public class Subscription implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联番剧 */
    private Long animeId;

    /** mikan 番组 ID */
    private Integer mikanBangumiId;

    /** mikan 字幕组 ID，为空表示全部 */
    private Integer subgroupId;

    /**
     * 字幕组名称，保存订阅时解析一次后落库。
     *
     * <p>不在读取时解析：订阅列表每次都要显示这个名字，若改成读时去 mikan 取，
     * 列表加载速度就被 mikan 的可用性绑住了 —— 主站被墙时连自己的订阅都看不了。
     * 落库的代价是它可能过时（mikan 改了组名），这个可以接受。</p>
     */
    private String subgroupName;

    /** 标题过滤关键词，逗号分隔（任一命中） */
    private String keyword;

    /** 分辨率偏好，如 1080p */
    private String resolutionPrefer;

    /** 语言偏好，如 简体 */
    private String languagePrefer;

    /** 发现新集是否自动下载 */
    private Boolean autoDownload;

    /** 是否启用 */
    private Boolean enabled;

    /** 上次检查时间 */
    private LocalDateTime lastCheckAt;

    /** 上次见到的最新种子，用于增量 */
    private String lastSeenInfohash;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
