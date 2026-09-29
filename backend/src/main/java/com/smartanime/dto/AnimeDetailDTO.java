package com.smartanime.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 番剧详情响应对象，在列表字段基础上附带剧集列表。
 *
 * <p>之所以让详情继承列表 DTO 而不是反过来，是因为列表接口是高频调用方，
 * 让它只加载自己需要的字段，能避免将来有人在列表里误用剧集列表造成大查询。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AnimeDetailDTO extends AnimeDTO {

    /** 剧集列表，按集数升序 */
    private List<EpisodeDTO> episodes;
}
