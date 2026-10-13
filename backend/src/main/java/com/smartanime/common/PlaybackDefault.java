package com.smartanime.common;

/**
 * 「这一集默认用哪种方式播」的唯一判定规则，对应规格 4.5。
 *
 * <p>判定只有两条：有外接字幕走 PotPlayer，否则走浏览器。这不是能力判断而是取舍 ——
 * 浏览器放得出这个文件，只是放不出 ASS 字幕（规格 4.5「外接字幕一律不渲染」）。
 * 所以**容器扩展名不参与判定**：MKV 无字幕时默认仍是浏览器，最多在菜单里给一句提示。</p>
 */
public final class PlaybackDefault {

    public static final String BROWSER = "browser";
    public static final String POTPLAYER = "potplayer";

    /** 有外接字幕时的理由文案，界面可直接显示 */
    public static final String SUBTITLE_REASON = "有外接字幕文件，改用 PotPlayer";

    private PlaybackDefault() {
    }

    public static String mode(String subtitlePath) {
        return hasSubtitle(subtitlePath) ? POTPLAYER : BROWSER;
    }

    public static String reason(String subtitlePath) {
        return hasSubtitle(subtitlePath) ? SUBTITLE_REASON : "";
    }

    private static boolean hasSubtitle(String subtitlePath) {
        return subtitlePath != null && !subtitlePath.isBlank();
    }
}
