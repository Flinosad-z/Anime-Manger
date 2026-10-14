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
     * 主键就是键名本身，所以必须显式写 {@link IdType#INPUT}。
     *
     * <p>全局 db-config 是 {@code id-type: auto}，而这张表没有自增列 ——
     * 少了这一行，MyBatis-Plus 插入时会照全局配置去取自增主键，生成的 SQL 直接不合法。</p>
     */
    @TableId(value = "setting_key", type = IdType.INPUT)
    private String settingKey;

    private String settingValue;

    /**
     * 最后修改时间。必须带 {@code FieldFill}，否则 {@code metaObjectHandler} 不会填它 ——
     * 那里的 strictInsertFill / strictUpdateFill 只认带这一注解的字段。
     * 建表语句里也有 DEFAULT / ON UPDATE 兜底，两边都写上是为了排查「改了没生效」时这一列一定看得见。
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
