package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 确认/取消一个待确认动作。
 *
 * <p><b>刻意只有 approve 一个字段。</b>执行目标必须取自服务端登记时存下来的那份参数 ——
 * 用户点的是「确认删除《A》」那张卡，如果这里能带参数，那真正被删的可以是别的东西。
 * 「只在请求里放 approve」这件事本身就是那条规则的实现，所以不要在 DTO 形状测试之外
 * 给它加字段。</p>
 */
@Data
public class ConfirmRequest implements Serializable {

    /** true 执行，false 取消 */
    private boolean approve;
}
