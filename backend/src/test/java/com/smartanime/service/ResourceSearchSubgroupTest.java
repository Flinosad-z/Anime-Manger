package com.smartanime.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.client.MikanClient;
import com.smartanime.common.PageResult;
import com.smartanime.dto.MikanRssItem;
import com.smartanime.dto.ResourceDTO;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.EpisodeMapper;
import com.smartanime.mapper.ResourceMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 守住「字幕组的宽松匹配真的接在搜索上了」。
 *
 * <p>{@link SubgroupMatchTest} 只验了 {@code subgroupMatches} 这个静态方法算得对不对，
 * 验不出它有没有被 {@code filter()} 用上——而「逻辑写对了、却没接进调用链」正是这个项目
 * 反复踩的一类问题：测试全绿，页面行为一点没变。匹配规则埋在流式调用里，从外面看不见，
 * 所以这里用假的 mikan 客户端把整个 {@code search()} 跑一遍。</p>
 *
 * <p>不需要 MySQL、Redis，也不需要网络：Redis 用 mock（拿不到连接时 {@code ResourceService}
 * 本来就会降级回源 mikan，走的正是生产里那条路），mikan 客户端直接喂固定的 RSS 条目。</p>
 */
class ResourceSearchSubgroupTest {

    private static final String KEYWORD = "魔都精兵的奴隶";

    /**
     * 补上 MyBatis-Plus 的实体表缓存。
     *
     * <p>{@code LambdaQueryWrapper} 靠这张缓存把 {@code Episode::getTorrentHash} 解析成列名，
     * 平时由 MyBatis-Plus 在注册 mapper 时建好。这里是纯单测、没有 Spring 上下文，
     * 不补的话 {@code toDtoList} 一构造 wrapper 就抛
     * 「can not find lambda cache for this entity [Episode]」——注意这跟被测逻辑无关，
     * 卡在的是「查这些资源在不在库里」这一步。</p>
     */
    @BeforeAll
    static void initTableInfoCache() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Episode.class);
    }

    // 四条原料：两条属于「喵萌」，一条无关，一条短片段的无关名字
    private static final List<MikanRssItem> RSS = List.of(
            item("hash-miao-moe", "喵萌奶茶屋", "简体", "1080p"),
            item("hash-miao-joint", "喵萌奶茶屋&LoliHouse", "简繁", "1080p"),
            item("hash-sakurato", "桜都字幕组", "简体", "1080p"),
            item("hash-ani", "ANi", "繁体", "720p"));

    @Test
    @DisplayName("用户说简称「喵萌」时，搜索真的筛出了「喵萌奶茶屋」的资源")
    void searchMatchesAbbreviatedSubgroup() {
        PageResult<ResourceDTO> page = service().search(KEYWORD, null, null, "喵萌", null, 1, 20);

        // 联合出品的那条也含「喵萌」，属于合理命中
        assertThat(subgroupsOf(page)).containsExactlyInAnyOrder("喵萌奶茶屋", "喵萌奶茶屋&LoliHouse");
    }

    @Test
    @DisplayName("精确名照旧命中，无关字幕组被排除")
    void exactNameStillMatchesAndUnrelatedIsExcluded() {
        PageResult<ResourceDTO> page = service().search(KEYWORD, null, null, "桜都字幕组", null, 1, 20);

        assertThat(subgroupsOf(page)).containsExactly("桜都字幕组");
    }

    @Test
    @DisplayName("筛不到的字幕组返回 0 条，而不是退回「不过滤」")
    void unknownSubgroupYieldsEmptyInsteadOfEverything() {
        PageResult<ResourceDTO> page = service().search(KEYWORD, null, null, "幻月字幕组", null, 1, 20);

        // 这一条是本次改动的底线：条件宁可筛出 0 条，也不能被静默忽略。
        // 静默忽略的结果里混着别的字幕组，而用户完全看不出自己说的条件已经没了
        assertThat(page.getTotal()).isZero();
        assertThat(page.getList()).isEmpty();
    }

    @Test
    @DisplayName("不传字幕组时不过滤，四条全出")
    void blankSubgroupDoesNotFilter() {
        PageResult<ResourceDTO> page = service().search(KEYWORD, null, null, null, null, 1, 20);

        assertThat(page.getTotal()).isEqualTo(4);
    }

    // ------------------------------------------------------------------
    // 组装
    // ------------------------------------------------------------------

    private ResourceService service() {
        MikanClient mikanClient = mock(MikanClient.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        EpisodeMapper episodeMapper = mock(EpisodeMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);

        when(mikanClient.searchByKeyword(anyString())).thenReturn(RSS);
        // toDtoList 会查「这些资源在不在库里」，mock 默认返回 null 会 NPE，这里给个空结果
        when(episodeMapper.selectList(any())).thenReturn(List.of());

        // Redis 故意不 stub：读缓存抛异常会被 ResourceService 吞掉并回源 mikan，
        // 这正是「Redis 不可用也不能影响功能」那条设计要走的分支
        return new ResourceService(mikanClient, resourceMapper, episodeMapper, redis, new ObjectMapper());
    }

    private List<String> subgroupsOf(PageResult<ResourceDTO> page) {
        return page.getList().stream().map(ResourceDTO::getSubgroup).toList();
    }

    private static MikanRssItem item(String hash, String subgroup, String language, String resolution) {
        MikanRssItem item = new MikanRssItem();
        item.setInfoHash(hash);
        item.setRawTitle("[" + subgroup + "] " + KEYWORD + " - 12 [" + resolution + "][" + language + "]");
        item.setSubgroup(subgroup);
        item.setLanguage(language);
        item.setResolution(resolution);
        return item;
    }
}
