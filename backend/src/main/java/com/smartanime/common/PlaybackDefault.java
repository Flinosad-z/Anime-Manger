package com.smartanime.common;

import java.util.Set;

/**
 * 「这一集默认用哪种方式播」的唯一判定规则，对应规格 4.5。
 *
 * <p>规则是「偏好在先、字幕兜底」：偏好三态（{@link #AUTO} / {@link #BROWSER} / {@link #POTPLAYER}）
 * 定方向，只有 {@link #AUTO} 时才回落到「有外接字幕走 PotPlayer」。字幕那条不是能力判断而是**取舍** ——
 * 浏览器放得出这个文件，只是放不出外接字幕（规格 4.5「外接字幕一律不渲染」）。所以
 * <b>容器扩展名不参与判定</b>：MKV 无字幕时默认仍是浏览器，最多在菜单里给一句提示。</p>
 *
 * <p>偏好是用户设的、从库里读出来的原值，不保证干净 —— 认不得的一律当 {@link #AUTO}，
 * 也就是这个开关出现之前的那套行为（规格 4.5「认不得的值一律当 auto」）。</p>
 */
public final class PlaybackDefault {

    /** 自动：这一集有没有外接字幕决定走哪边。缺省档，也是这个开关出现之前的行为 */
    public static final String AUTO = "auto";
    public static final String BROWSER = "browser";
    public static final String POTPLAYER = "potplayer";

    /** 合法偏好，只有这三个 */
    public static final Set<String> PREFERENCES = Set.of(AUTO, BROWSER, POTPLAYER);

    /** 有外接字幕时的理由文案，界面可直接显示 */
    public static final String SUBTITLE_REASON = "有外接字幕文件，改用 PotPlayer";

    /**
     * 偏好是浏览器、但这一集有外接字幕时的理由文案。
     *
     * <p>六格判定表里唯一「你设的东西让你少了个功能」的一格，必须说出来 ——
     * 否则用户只会看到字幕没了，不知道是自己设的（规格 4.5）。</p>
     */
    public static final String FORCED_BROWSER_REASON = "你的默认播放方式是浏览器，这一集的外接字幕不会显示";

    private PlaybackDefault() {
    }

    public static String mode(String subtitlePath, String preference) {
        String normalized = normalizePreference(preference);
        if (BROWSER.equals(normalized)) {
            return BROWSER;
        }
        if (POTPLAYER.equals(normalized)) {
            return POTPLAYER;
        }
        // auto：这一档才回落到字幕
        return hasSubtitle(subtitlePath) ? POTPLAYER : BROWSER;
    }

    public static String reason(String subtitlePath, String preference) {
        if (!hasSubtitle(subtitlePath)) {
            return "";
        }
        // 有字幕时只有两种说法：auto 与 potplayer 那两格说的是同一件事（改用 PotPlayer），
        // browser 那一格说的是相反的事（字幕不会显示），所以它单独一句。
        return BROWSER.equals(normalizePreference(preference)) ? FORCED_BROWSER_REASON : SUBTITLE_REASON;
    }

    /**
     * 读路径的归一化：认不得的一律当 {@link #AUTO}，**不抛异常**。
     *
     * <p>库里可能存着脏值（手工改过、旧版本写过、值拼错），而调用方是「取剧集列表」——
     * 为了一个坏值让整页打不开，比退回到有据可查的 auto 糟得多。</p>
     */
    public static String normalizePreference(String preference) {
        if (preference == null) {
            return AUTO;
        }
        String normalized = preference.trim().toLowerCase();
        return PREFERENCES.contains(normalized) ? normalized : AUTO;
    }

    /**
     * 写路径的合法性校验，与 {@link #normalizePreference} 是两件事。
     *
     * <p>读要兜底、写要拒绝：把用户发来的垃圾值悄悄存成 auto，会让「设了但没生效」变成
     * 一个查不出来的静默问题 —— 前端只会看到 200 和一句 ok。</p>
     */
    public static boolean isValidPreference(String preference) {
        if (preference == null) {
            return false;
        }
        return PREFERENCES.contains(preference.trim().toLowerCase());
    }

    private static boolean hasSubtitle(String subtitlePath) {
        return subtitlePath != null && !subtitlePath.isBlank();
    }
}
