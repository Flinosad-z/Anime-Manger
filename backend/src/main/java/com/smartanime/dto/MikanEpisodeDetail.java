package com.smartanime.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * mikan 单集页（/Home/Episode/{hash}）的解析结果。
 *
 * <p>这是获取磁力链接的唯一途径：RSS 不含 magnet，必须回抓 HTML 页面。</p>
 */
@Data
public class MikanEpisodeDetail implements Serializable {

    private String infoHash;

    /** 标题，已做 HTML 实体解码 */
    private String title;

    /** 磁力链接，已做 HTML 反转义 */
    private String magnet;

    /** .torrent 地址，已补全为绝对 URL */
    private String torrentUrl;

    private String subgroup;

    /** 页面显示的体积文本，如 528.39 MB */
    private String sizeText;
}
