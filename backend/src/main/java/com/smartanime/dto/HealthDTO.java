package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 系统健康检查响应对象，对应规格文档 4.8。
 *
 * <p>形状与前端 {@code HealthItem} / {@code SystemHealth} 类型逐一对应，
 * 而前端类型定义（{@code frontend/src/api/types.ts}）才是这个接口的契约。</p>
 *
 * <p>这里曾经是「组件名 → {up, detail}」的 Map，理由是「以后加依赖不用改 DTO」。
 * 结果是设置页渲染出 {@code status} 与 {@code components} 两张假卡片，
 * 七个真实依赖一个都看不到：前端读的是 {@code state}/{@code name},
 * 后端发的是 {@code up}，两边字段名对不上而不报错。
 * 列表同样能靠追加元素扩展，所以改回列表并没有牺牲那点扩展性。</p>
 */
@Data
public class HealthDTO implements Serializable {

    /** 全部依赖可用 */
    public static final String UP = "UP";

    /** 有依赖不可用；也用于「能用但有降级」的情况（如 mikan 主域被墙走了备用域） */
    public static final String DEGRADED = "DEGRADED";

    /** 该依赖探测失败 */
    public static final String DOWN = "DOWN";

    /** 检测时间 */
    private LocalDateTime checkedAt = LocalDateTime.now();

    /** 总体状态：全部 UP 才是 UP，否则 DEGRADED */
    private String status = UP;

    private List<Item> items = new ArrayList<>();

    /** 单个依赖的状态 */
    @Data
    public static class Item implements Serializable {

        /** 稳定的机器名（{@code mysql} / {@code qbittorrent} …），前端用它做列表 key */
        private String key;

        /** 展示名称，前端直接显示 */
        private String name;

        /** {@link HealthDTO#UP} / {@link HealthDTO#DEGRADED} / {@link HealthDTO#DOWN} */
        private String state;

        /** 成功时是版本、路径等回显信息，失败时是原因 */
        private String detail;

        /** 探测耗时（毫秒） */
        private Long latencyMs;
    }

    /**
     * 追加一项探测结果。
     *
     * <p>只有全部依赖都是 UP，总体状态才是 UP —— 任何一项非 UP
     * （包括 DEGRADED）都会把总体拉成 DEGRADED。</p>
     */
    public void add(String key, String name, String state, String detail, Long latencyMs) {
        Item item = new Item();
        item.setKey(key);
        item.setName(name);
        item.setState(state);
        item.setDetail(detail);
        item.setLatencyMs(latencyMs);
        items.add(item);
        if (!UP.equals(state)) {
            this.status = DEGRADED;
        }
    }
}
