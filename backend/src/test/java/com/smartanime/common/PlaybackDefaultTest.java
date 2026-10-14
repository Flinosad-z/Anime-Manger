package com.smartanime.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 守着规格 4.5 那张六行判定表。
 *
 * <p>规则是「偏好在先、字幕兜底」，且只在 {@link PlaybackDefault} 这一处。每一格都要断言 ——
 * 这张表错一格的后果不是报错，而是**某一类集默默指向了另一边**，用户只会觉得「有时候能播有时候不能」。
 * 这是整条链路上唯一没有运行时反馈的地方，所以格子得数着测。</p>
 */
class PlaybackDefaultTest {

    private static final String SUB = "D:/Anime/[Sub] EP01.ass";

    @Test
    void auto有字幕时走potplayer并说明理由() {
        assertEquals(PlaybackDefault.POTPLAYER, PlaybackDefault.mode(SUB, PlaybackDefault.AUTO));
        assertEquals(PlaybackDefault.SUBTITLE_REASON, PlaybackDefault.reason(SUB, PlaybackDefault.AUTO));
        assertFalse(PlaybackDefault.SUBTITLE_REASON.isBlank());
    }

    @Test
    void auto没字幕时走浏览器且理由为空串() {
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode(null, PlaybackDefault.AUTO));
        assertEquals("", PlaybackDefault.reason(null, PlaybackDefault.AUTO),
                "没有特别理由时是空串而不是 null（规格 4.2 字段表）");
        // 空白串与 null 等价：SubtitleFinder.find 找不到时给的是 null，但别让「空串」走成另一条路
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode("", PlaybackDefault.AUTO));
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode("   ", PlaybackDefault.AUTO));
        assertEquals("", PlaybackDefault.reason("   ", PlaybackDefault.AUTO));
    }

    @Test
    void 偏好浏览器时有字幕的集也走浏览器并提醒字幕不会显示() {
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode(SUB, PlaybackDefault.BROWSER));
        assertEquals(PlaybackDefault.FORCED_BROWSER_REASON, PlaybackDefault.reason(SUB, PlaybackDefault.BROWSER));
        assertFalse(PlaybackDefault.FORCED_BROWSER_REASON.isBlank());
        assertNotEquals(PlaybackDefault.SUBTITLE_REASON, PlaybackDefault.FORCED_BROWSER_REASON,
                "这两句说的是完全相反的事，措辞撞车等于没解释");
        // 这一格没有第二层含义：没字幕时理由留空
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode(null, PlaybackDefault.BROWSER));
        assertEquals("", PlaybackDefault.reason(null, PlaybackDefault.BROWSER));
    }

    @Test
    void 偏好potplayer时没字幕的集也走potplayer() {
        assertEquals(PlaybackDefault.POTPLAYER, PlaybackDefault.mode(SUB, PlaybackDefault.POTPLAYER));
        assertEquals(PlaybackDefault.SUBTITLE_REASON, PlaybackDefault.reason(SUB, PlaybackDefault.POTPLAYER),
                "有字幕这一格的理由与 auto 档相同（规格 4.5 表下那句）");
        assertEquals(PlaybackDefault.POTPLAYER, PlaybackDefault.mode(null, PlaybackDefault.POTPLAYER));
        assertEquals("", PlaybackDefault.reason(null, PlaybackDefault.POTPLAYER), "没理由就别编一句");
    }

    @Test
    void 认不得的偏好一律当auto() {
        String[] dirty = { null, "", "   ", "browser2", "potPlayer2", "1", "AUTOO" };
        for (String value : dirty) {
            assertEquals(PlaybackDefault.POTPLAYER, PlaybackDefault.mode(SUB, value),
                    "脏值「" + value + "」没被当成 auto：有字幕的集该走 potplayer");
            assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.mode(null, value),
                    "脏值「" + value + "」没被当成 auto：没字幕的集该走浏览器");
        }
    }

    @Test
    void 归一化与合法性校验是两件事() {
        assertEquals(PlaybackDefault.AUTO, PlaybackDefault.normalizePreference(null));
        assertEquals(PlaybackDefault.AUTO, PlaybackDefault.normalizePreference("nope"));
        assertEquals(PlaybackDefault.AUTO, PlaybackDefault.normalizePreference(""));
        assertEquals(PlaybackDefault.BROWSER, PlaybackDefault.normalizePreference("  BROWSER "),
                "大小写与首尾空白按同一个值处理");
        assertEquals(PlaybackDefault.POTPLAYER, PlaybackDefault.normalizePreference("PotPlayer"));

        assertTrue(PlaybackDefault.isValidPreference("auto"));
        assertTrue(PlaybackDefault.isValidPreference("Browser"), "与 normalize 一样不区分大小写");
        assertTrue(PlaybackDefault.isValidPreference("  POTPLAYER "));
        assertFalse(PlaybackDefault.isValidPreference(null), "写路径要拒绝空值，而不是兜底成 auto");
        assertFalse(PlaybackDefault.isValidPreference(""));
        assertFalse(PlaybackDefault.isValidPreference("chrome"));
    }

    @Test
    void 两种方式与三档偏好是两套字面量() {
        assertNotEquals(PlaybackDefault.BROWSER, PlaybackDefault.POTPLAYER);
        assertNotEquals(PlaybackDefault.mode(null, PlaybackDefault.AUTO),
                PlaybackDefault.mode(SUB, PlaybackDefault.AUTO),
                "两种情况在 auto 档下必须真的走不同的路，否则整条规则等于没写");
        assertEquals(3, PlaybackDefault.PREFERENCES.size());
        assertTrue(PlaybackDefault.PREFERENCES.contains(PlaybackDefault.AUTO));
        assertTrue(PlaybackDefault.PREFERENCES.contains(PlaybackDefault.BROWSER));
        assertTrue(PlaybackDefault.PREFERENCES.contains(PlaybackDefault.POTPLAYER));
    }
}
