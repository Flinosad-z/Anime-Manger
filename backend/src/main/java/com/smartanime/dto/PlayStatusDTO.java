package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 播放器可用性，对应 GET /api/play/status。
 *
 * <p>刻意与 {@link PlayResultDTO} 分开，而不是复用它的 {@code success}：
 * 两者问的不是同一件事。{@code success} 是「这一次播放启动成功了吗」，
 * {@code available} 是「这台机器上找得到 PotPlayer 吗」。</p>
 *
 * <p>之前复用同一个对象，结果是前端 {@code PlayStatus} 类型里的 {@code available}
 * 永远读不到值 —— 设置页会把「PotPlayer 可用」显示成「未检测到 PotPlayer」，
 * 而接口没有任何异常。字段名对不上就是这样，不报错，只显示错的结论。</p>
 */
@Data
public class PlayStatusDTO implements Serializable {

    /** 是否找到可用的播放器 */
    private Boolean available;

    /** 探测到的 exe 路径，没找到时为 null */
    private String playerPath;

    /** 探测过程说明，找不到时是原因 */
    private String message;
}
