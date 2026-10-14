package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 「默认播放方式」偏好，对应规格 4.5 的两个端点。
 *
 * <p>请求体与响应体是同一个形状（就一个字段），所以只有一个类 ——
 * 分成两个类只会让人怀疑它们是不是不一样。</p>
 */
@Data
public class PlayPreferenceDTO implements Serializable {

    /** auto / browser / potplayer */
    private String preference;
}
