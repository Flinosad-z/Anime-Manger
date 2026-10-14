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
 * 单行键值配置表实体，对应 schema.sql 的 {@code app_setting}。
 *
 * <p>这张表放的是「用户在界面里改、且必须活过一次重启」的偏好 —— 配置文件管部署环境，
 * 这里管用户的选择（规格 4.5「偏好存在哪」）。目前只有 {@code play.preference} 一个键。</p>
 */
@Data
@TableName("app_setting")
public class AppSetting implements Serializable {

    /**
     * 主键就是键名本身，由业务侧给定 —— 这张表没有自增列，所以显式声明 {@link IdType#INPUT}。
     *
     * <p>但这一行**分辨不出来**：全局 db-config 虽然是 {@code id-type: auto}，去掉 {@code type}
     * 在运行期却是 no-op —— MyBatis-Plus 3.5.7 生成 INSERT 时，回退成的 {@code AUTO} 只是给主键列
     * 多套一层 {@code <if test="settingKey != null">} 守卫，而调用方每次插入都先
     * {@code setSettingKey(...)}，守卫必过，两条 SQL 逐字节相同（两次独立探针各跑一遍真 MySQL +
     * 真 jar + 真 PUT，后端自己打出来的都是
     * {@code INSERT INTO app_setting ( setting_key, setting_value, updated_at ) VALUES ( ?, ?, ? )}
     * —— 只差绑定的时间值，见 {@code outputs/e2e/evidence/pref-probe-sql-*.log}；去掉后真链路
     * 9 段全绿，见 {@code docs/04-实施计划-默认播放方式.md} Task 2 Step 11 第 5 项）。
     * 所以它表达的是意图，**不是**一条有测试守着的行为。</p>
     */
    @TableId(value = "setting_key", type = IdType.INPUT)
    private String settingKey;

    private String settingValue;

    /**
     * 最后修改时间。必须带 {@code FieldFill}，否则 {@code metaObjectHandler} 不会填它 ——
     * 那里的 strictInsertFill / strictUpdateFill 只认带这一注解的字段。
     *
     * <p>注意 strict 填充**只在字段为 null 时**生效。所以更新路径的调用方要把这个字段置 null
     * 再更新（见 {@code PlayPreferenceService.update}），否则读回来的实体会带着旧值把它显式写回去，
     * 连建表语句里的 {@code ON UPDATE CURRENT_TIMESTAMP} 也会被压掉。
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
