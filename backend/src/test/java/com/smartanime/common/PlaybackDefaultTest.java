package com.smartanime.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 守着规格 4.5 的两行判定表。规则只有两条，且**只在这里一处**。
 */
class PlaybackDefaultTest {

    @Test
    void 有外接字幕时默认走potplayer并说明理由() {
        assertEquals(PlaybackDefault.POTPLAYER, PlaybackDefault.mode("D:/Anime/EP01.ass"));
        assertEquals(PlaybackDefault.SUBTITLE_REASON, PlaybackDefault.reason("D:/Anime/EP01.ass"));
        assertFalse(PlaybackDefault.SUBTITLE_REASON.isBlank());
    }

    @Test
    void 没有外接字幕时默认走浏览器且理由为空串() {
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode(null));
        assertEquals("", PlaybackDefault.reason(null), "没有特别理由时是空串，不是 null（规格 4.2 字段表）");
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode(""));
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode("   "));
        assertEquals("", PlaybackDefault.reason("   "));
    }

    @Test
    void 两种方式是两个不同的值() {
        assertNotEquals(PlaybackDefault.BROWSER, PlaybackDefault.POTPLAYER);
        assertNotEquals(PlaybackDefault.mode(null), PlaybackDefault.mode("x.ass"),
                "两种情况的默认方式必须真的不同，否则整条规则等于没写");
    }
}
