package com.smartanime.service;

import com.smartanime.common.BizException;
import com.smartanime.common.PlaybackDefault;
import com.smartanime.entity.AppSetting;
import com.smartanime.mapper.AppSettingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 守着「偏好存在库里、读要兜底、写要拒绝」。
 *
 * <p>这里唯一不测的是 {@code updated_at} 有没有被填上：那一列由
 * {@code MybatisPlusConfig.metaObjectHandler} 在 SQL 生成前填，用假 Mapper 测不到 ——
 * 它由真链路（Task 5）证明。</p>
 */
class PlayPreferenceServiceTest {

    private AppSettingMapper mapper;
    private PlayPreferenceService service;

    @BeforeEach
    void setUp() {
        mapper = mock(AppSettingMapper.class);
        service = new PlayPreferenceService(mapper);
    }

    private AppSetting row(String value) {
        AppSetting row = new AppSetting();
        row.setSettingKey(PlayPreferenceService.KEY);
        row.setSettingValue(value);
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
