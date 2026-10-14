package com.smartanime.service;

import com.smartanime.common.BizException;
import com.smartanime.common.ErrorCode;
import com.smartanime.common.PlaybackDefault;
import com.smartanime.entity.AppSetting;
import com.smartanime.mapper.AppSettingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 「默认播放方式」偏好的读写，对应规格 4.5。
 *
 * <p><b>不做内存缓存。</b>每次读都是主键点查，单行表的代价可以忽略；而缓存会引入一类
 * 最难自查的静默 bug —— 手工改了库里的值，界面上的默认方式要重启才变，症状是
 * 「改了没生效」，查起来要绕一大圈（规格 4.5）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayPreferenceService {

    /** 库里只有这一个键。键名字面量只写在这里，别处不要再写第二遍 */
    public static final String KEY = "play.preference";

    private final AppSettingMapper appSettingMapper;

    /**
     * 当前偏好，恒为三个合法字面量之一。
     *
     * <p>库里没有这一行（新装的库第一次用、升级上来的库还没设过）、或者值认不得，都当 {@code auto}
     * —— 那正是这个开关出现之前的行为。</p>
     */
    public String current() {
        AppSetting row = appSettingMapper.selectById(KEY);
        return PlaybackDefault.normalizePreference(row == null ? null : row.getSettingValue());
    }

    /** 写入偏好，返回归一化后的值。认不得的值**拒绝**而不是兜底成 auto */
    @Transactional
    public String update(String preference) {
        if (!PlaybackDefault.isValidPreference(preference)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "播放方式只能是 "
                    + PlaybackDefault.AUTO + " / " + PlaybackDefault.BROWSER + " / " + PlaybackDefault.POTPLAYER
                    + "，收到的是：" + preference);
        }
        String normalized = PlaybackDefault.normalizePreference(preference);

        // 先查再分支，而不是「先 update、影响 0 行再 insert」：后者要依赖
        // updateById 的返回值语义（受影响行数还是匹配行数，随驱动的 CLIENT_FOUND_ROWS 变），
        // 值没变时可能被当成「行不存在」。这里多一次主键点查，换掉一个不好查的坑。
        AppSetting existing = appSettingMapper.selectById(KEY);
        AppSetting row = existing == null ? new AppSetting() : existing;
        row.setSettingKey(KEY);
        row.setSettingValue(normalized);
        if (existing == null) {
            appSettingMapper.insert(row);
        } else {
            // 置 null 之后再更新，是为了让 MybatisPlusConfig 里那个 MetaObjectHandler
            // 有机会把 updated_at 填成当前时间（strictUpdateFill 只填 null 字段）；
            // 万一填充没发生，这一列也不会进 SET，MySQL 的 ON UPDATE CURRENT_TIMESTAMP 会接手。
            // 直接更新读回来的实体不行：那个字段带着旧值，会被显式写回去，反而压掉 ON UPDATE。
            existing.setUpdatedAt(null);
            appSettingMapper.updateById(existing);
        }
        log.info("默认播放方式改为 {}（键 {}）", normalized, KEY);
        return normalized;
    }
}
