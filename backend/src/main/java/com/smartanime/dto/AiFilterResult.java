package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 筛选解析结果，对应前端 {@code AiFilterResult}。
 *
 * <p>字段刻意全部用 String 而不是枚举：这个对象有一半的字段是**大模型直接生成**的，
 * 一旦模型返回了枚举外的值，Jackson 反序列化会直接抛异常，整条链路退化成错误提示；
 * 而用 String 接住、再做一次白名单归一（见 {@code FilterTextParser#normalize}），
 * 最差情况只是丢掉一个字段，其余条件仍然可用。</p>
 */
@Data
public class AiFilterResult implements Serializable {

    /** 从描述里提取的番剧名；未识别到时回落为原始输入 */
    private String keyword;

    /** 分辨率，取值 2160p / 1440p / 1080p / 720p */
    private String resolution;

    /** 语言，取值 简体 / 繁体 / 简繁 / 简日 / 简繁日 / 日语 */
    private String language;

    /** 字幕组名称，必须是候选列表里真实存在的名称 */
    private String subgroup;

    /** 排序方式，取值 size / date / seeders */
    private String sort;

    /** 面向用户的一句解释：识别到了什么，哪些没识别出来 */
    private String explain;
}
