package com.smartanime.service;

import com.smartanime.common.BizException;
import com.smartanime.common.PlaybackDefault;
import com.smartanime.entity.AppSetting;
import com.smartanime.mapper.AppSettingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 守着「偏好存在库里、读要兜底、写要拒绝」。
 *
 * <p>{@code updated_at} 被测试到的是**一半**：这里能钉住更新前实体确实被置 null
 * （见 {@code 已有行时是update不是insert}），但「置 null 之后真的被填上当前时间」
 * 由 {@code MybatisPlusConfig.metaObjectHandler} 在 SQL 生成前完成，用假 Mapper 测不到。</p>
 *
 * <p>另一半（「置 null 之后真的被填上当前时间」）分两条路，能证到的程度不一样：**插入**路径上
 * 「处理器真的写值了」由真链路证明，而且**真区分得了** —— 带 {@code @TableField(fill = …)} 的字段
 * 在 INSERT 里是被**无条件**列进列名表的，实测去掉填充，那条语句就是
 * {@code INSERT INTO app_setting (setting_key, setting_value, updated_at) VALUES (?,?,?)}，
 * MySQL 直接报 {@code Column 'updated_at' cannot be null}。**更新**路径上这一半证不了：
 * 更新时字段为 null 会被从 SET 里省掉、由建表语句的 {@code ON UPDATE CURRENT_TIMESTAMP} 接管，
 * 处理器跑没跑结果一样 —— 所以这里也不假装测它。更新路径真正要区分的是另一件事：把从库里读回来
 * 的旧值显式写回，会连 {@code ON UPDATE} 一起压掉（那一列会停在旧值上）—— 那由真链路的
 * 「{@code updated_at} 严格前进」抓住。</p>
 */
class PlayPreferenceServiceTest {

    private static final LocalDateTime PAST = LocalDateTime.of(2020, 1, 1, 0, 0);

    private AppSettingMapper mapper;
    private PlayPreferenceService service;

    @BeforeEach
    void setUp() {
        mapper = mock(AppSettingMapper.class);
        service = new PlayPreferenceService(mapper);
    }

    /**
     * 模拟从库里读回来的一行 —— 注意 {@code updatedAt} **不是 null**，
     * 真实的行一定有值（建表语句给了 DEFAULT / ON UPDATE）。这个细节是必要的：
     * 「更新前把 updated_at 置 null」那一步只有在这个字段非空时才看得出区别。
     */
    private AppSetting row(String value) {
        AppSetting row = new AppSetting();
        row.setSettingKey(PlayPreferenceService.KEY);
        row.setSettingValue(value);
        row.setUpdatedAt(PAST);
        return row;
    }

    @Test
    void 库里没有这一行时是auto() {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(null);
        assertEquals(PlaybackDefault.AUTO, service.current());
    }

    @Test
    void 库里存的值原样读出() {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(row("potplayer"));
        assertEquals(PlaybackDefault.POTPLAYER, service.current());
    }

    @Test
    void 库里被手工改坏的值当auto而不是抛异常() {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(row("PotPlayer2"));
        assertEquals(PlaybackDefault.AUTO, service.current(), "读路径要兜底：取剧集列表不能因为一个坏值整个失败");
    }

    @Test
    void 首次写入是insert且键名写对了() {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(null);

        assertEquals(PlaybackDefault.BROWSER, service.update("browser"));

        ArgumentCaptor<AppSetting> captor = ArgumentCaptor.forClass(AppSetting.class);
        verify(mapper).insert(captor.capture());
        verify(mapper, never()).updateById(any(AppSetting.class));
        assertEquals(PlayPreferenceService.KEY, captor.getValue().getSettingKey(),
                "键名写错就等于偏好根本没存下来（读的时候永远查不到）");
        assertEquals("browser", captor.getValue().getSettingValue());
    }

    @Test
    void 已有行时是update不是insert() {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(row("auto"));

        assertEquals(PlaybackDefault.POTPLAYER, service.update("potplayer"));

        ArgumentCaptor<AppSetting> captor = ArgumentCaptor.forClass(AppSetting.class);
        verify(mapper).updateById(captor.capture());
        verify(mapper, never()).insert(any(AppSetting.class));
        assertEquals("potplayer", captor.getValue().getSettingValue());
        assertNull(captor.getValue().getUpdatedAt(),
                "更新前必须把 updated_at 置 null：strictUpdateFill 只填 null 字段，"
                        + "带着从库里读回来的旧值更新，旧值会被显式写进 SET，"
                        + "连 MySQL 的 ON UPDATE CURRENT_TIMESTAMP 也被压掉");
    }

    @Test
    void 辅助方法给出的旧行带非空时间戳() {
        assertNotNull(row("auto").getUpdatedAt(),
                "上面那条断言全靠这个字段非空才有效；它要是退回 null，那条断言会变成永远成立");
    }

    @Test
    void 写入会把大小写与空白归一化后再存() {
        when(mapper.selectById(PlayPreferenceService.KEY)).thenReturn(row("auto"));

        assertEquals(PlaybackDefault.BROWSER, service.update("  BROWSER  "));

        ArgumentCaptor<AppSetting> captor = ArgumentCaptor.forClass(AppSetting.class);
        verify(mapper).updateById(captor.capture());
        assertEquals("browser", captor.getValue().getSettingValue(), "存进库的必须是三个字面量之一");
    }

    @Test
    void 认不得的值拒绝写入而不是兜底成auto() {
        for (String bad : new String[]{ null, "", "   ", "chrome", "POTPLAYER2" }) {
            BizException e = assertThrows(BizException.class, () -> service.update(bad),
                    "「" + bad + "」应该被拒绝");
            assertEquals(400, e.getErrorCode().getCode(), "前端要靠这个码决定是否把 message 直接显示出来");
        }
        verify(mapper, never()).insert(any(AppSetting.class));
        verify(mapper, never()).updateById(any(AppSetting.class));
    }
}
