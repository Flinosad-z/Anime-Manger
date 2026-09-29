package com.smartanime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.client.MikanClient;
import com.smartanime.client.MikanTitleParser;
import com.smartanime.common.BizException;
import com.smartanime.common.PageResult;
import com.smartanime.dto.MikanEpisodeDetail;
import com.smartanime.dto.MikanRssItem;
import com.smartanime.dto.ResourceDTO;
import com.smartanime.dto.SubgroupStatDTO;
import com.smartanime.entity.Episode;
import com.smartanime.entity.ResourceItem;
import com.smartanime.mapper.EpisodeMapper;
import com.smartanime.mapper.ResourceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 资源搜索与磁力获取。
 *
 * <p>搜索是整条链路里最重的一步：mikan 一次搜索要拉一整份 RSS，而前端在「发现资源」页
 * 会反复换筛选条件。所以这里做了两层处理——把原始 RSS 结果整体缓存到 Redis，
 * 筛选与排序全部在内存里做；这样换字幕组/换分辨率不会重新打 mikan，也不会触发它的限流。</p>
 *
 * <p>缓存的是「原始 item 列表」而不是「某一组筛选条件下的结果」，
 * 因为后者会让缓存键随筛选条件组合爆炸，前者只有关键词一个维度。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceService {

    private static final String CACHE_PREFIX = "smartanime:mikan:search:";
    /** 10 分钟：番剧资源更新以小时计，这个 TTL 足够新鲜，又能挡住前端连续换筛选的重复请求 */
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final MikanClient mikanClient;
    private final ResourceMapper resourceMapper;
    private final EpisodeMapper episodeMapper;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------------------
    // 搜索
    // ------------------------------------------------------------------

    /**
     * 拉取某关键词的全部 RSS 条目（走缓存）。
     *
     * <p>Redis 不可用时直接回源 mikan：缓存是加速手段，不该成为功能可用性的前提。</p>
     */
    public List<MikanRssItem> searchRaw(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String cacheKey = CACHE_PREFIX + cacheKeyOf(keyword);
        String cached = readCache(cacheKey);
        if (cached != null) {
            try {
                List<MikanRssItem> items = objectMapper.readValue(cached, new TypeReference<List<MikanRssItem>>() {
                });
                log.debug("命中资源搜索缓存：{} 条", items.size());
                return items;
            } catch (Exception e) {
                log.warn("资源搜索缓存反序列化失败，回源 mikan：{}", e.getMessage());
            }
        }
        List<MikanRssItem> items = mikanClient.searchByKeyword(keyword);
        writeCache(cacheKey, items);
        return items;
    }

    /**
     * 搜索并筛选，对应 GET /api/resources/search。
     *
     * <p>分页在内存中完成，因为 mikan 搜索 RSS 一次就返回全部（上限 100 条），
     * 没有服务端分页可用。</p>
     */
    public PageResult<ResourceDTO> search(String keyword, String resolution, String language,
                                          String subgroup, String sort, long pageNo, long size) {
        if (keyword == null || keyword.isBlank()) {
            throw new BizException("关键词不能为空");
        }
        List<MikanRssItem> filtered = filter(searchRaw(keyword), resolution, language, subgroup);
        sortItems(filtered, sort);

        long total = filtered.size();
        int from = (int) Math.max(0, (pageNo - 1) * size);
        int to = (int) Math.min(filtered.size(), from + size);
        List<MikanRssItem> pageItems = from >= filtered.size() ? List.of() : filtered.subList(from, to);

        List<ResourceDTO> list = toDtoList(pageItems);
        return PageResult.of(total, pageNo, size, list);
    }

    /** 字幕组分布，用于「发现资源」页的筛选器 */
    public List<SubgroupStatDTO> subgroups(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        return searchRaw(keyword).stream()
                .filter(item -> item.getSubgroup() != null && !item.getSubgroup().isBlank())
                .collect(Collectors.groupingBy(MikanRssItem::getSubgroup, Collectors.counting()))
                .entrySet().stream()
                .map(entry -> {
                    SubgroupStatDTO dto = new SubgroupStatDTO();
                    dto.setSubgroup(entry.getKey());
                    dto.setCount(entry.getValue().intValue());
                    return dto;
                })
                .sorted(Comparator.comparing(SubgroupStatDTO::getCount).reversed())
                .toList();
    }

    /**
     * 按需获取磁力链接。
     *
     * <p>RSS 里没有 magnet，只能回抓单集页；拿到后写回 resource 表，
     * 这样重复点击「下载」不必再去抓一次页面。</p>
     */
    @Transactional
    public String magnet(String infoHash) {
        ResourceItem existing = findByInfoHash(infoHash);
        if (existing != null && existing.getMagnet() != null && !existing.getMagnet().isBlank()) {
            return existing.getMagnet();
        }
        MikanEpisodeDetail detail = mikanClient.fetchEpisodeDetail(infoHash);
        if (detail.getMagnet() == null || detail.getMagnet().isBlank()) {
            throw BizException.external("未能从 mikan 单集页取到磁力链接：" + infoHash);
        }
        if (existing == null) {
            // 直接拿 infoHash 下载（例如从 AI 助手或外部粘贴）时 resource 表里没有这条记录，
            // 但下载任务需要 resource_id 做溯源，所以用单集页信息补一条最小记录
            existing = new ResourceItem();
            existing.setInfohash(infoHash.toLowerCase(Locale.ROOT));
            existing.setTitle(detail.getTitle() != null ? detail.getTitle() : infoHash);
            existing.setSubgroup(detail.getSubgroup());
            existing.setTorrentUrl(detail.getTorrentUrl());
            existing.setSizeBytes(MikanTitleParser.parseSizeText(detail.getSizeText()));
            existing.setSource("MANUAL");
            existing.setMagnet(detail.getMagnet());
            resourceMapper.insert(existing);
            return detail.getMagnet();
        }
        existing.setMagnet(detail.getMagnet());
        resourceMapper.updateById(existing);
        return detail.getMagnet();
    }

    // ------------------------------------------------------------------
    // 资源落库
    // ------------------------------------------------------------------

    public ResourceItem findByInfoHash(String infoHash) {
        if (infoHash == null || infoHash.isBlank()) {
            return null;
        }
        return resourceMapper.selectOne(new LambdaQueryWrapper<ResourceItem>()
                .eq(ResourceItem::getInfohash, infoHash.toLowerCase(Locale.ROOT))
                .last("LIMIT 1"));
    }

    /**
     * 把 RSS 条目落库（幂等）。
     *
     * <p>下载动作依赖 resource 表的 id 建立「任务 ← 资源」的溯源关系，
     * 所以提交下载时必须确保这条记录存在。</p>
     */
    @Transactional
    public ResourceItem persist(MikanRssItem item, String source) {
        ResourceItem existing = findByInfoHash(item.getInfoHash());
        if (existing != null) {
            // 单集页抓到的 magnet 是宝贵信息，更新时不能覆盖掉
            if (existing.getMagnet() == null && item.getTorrentUrl() != null) {
                existing.setTorrentUrl(item.getTorrentUrl());
                resourceMapper.updateById(existing);
            }
            return existing;
        }
        ResourceItem entity = new ResourceItem();
        entity.setInfohash(item.getInfoHash().toLowerCase(Locale.ROOT));
        entity.setTitle(item.getRawTitle());
        entity.setSubgroup(item.getSubgroup());
        entity.setEpisodeNo(item.getEpisodeNo());
        entity.setEpisodeRange(item.getEpisodeRange());
        entity.setLanguage(item.getLanguage());
        entity.setResolution(item.getResolution());
        entity.setFormat(item.getFormat());
        entity.setSizeBytes(item.getSizeBytes());
        entity.setTorrentUrl(item.getTorrentUrl());
        entity.setEpisodeUrl(item.getEpisodeUrl());
        entity.setPublishedAt(item.getPublishedAt());
        entity.setSource(source);
        resourceMapper.insert(entity);
        return entity;
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private List<MikanRssItem> filter(List<MikanRssItem> items, String resolution, String language, String subgroup) {
        return items.stream()
                .filter(item -> resolution == null || resolution.isBlank()
                        || resolution.equalsIgnoreCase(item.getResolution()))
                .filter(item -> language == null || language.isBlank()
                        || languageMatches(language, item.getLanguage()))
                .filter(item -> subgroupMatches(subgroup, item.getSubgroup()))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * 字幕组筛选：先精确，再退化为互相包含。
     *
     * <p>为什么不保持原来的纯精确匹配：用户和 AI 说出口的往往是简称。「优先喵萌字幕组」
     * 对应的资源里写的是「喵萌奶茶屋」，纯精确匹配筛出 0 条，看起来就像这个字幕组没做这部番——
     * 用户没有任何线索看出是匹配方式的问题。</p>
     *
     * <p>包含方向是双向的：既认「筛选词 ⊂ 资源名」（喵萌 ⊂ 喵萌奶茶屋），
     * 也认「资源名 ⊂ 筛选词」（用户写了全称、资源里反而是简称）。
     * 短于 2 个字的一侧不参与包含——单个字（如「A」「喵」）几乎能命中所有名字，那种匹配没法解释。</p>
     *
     * <p>刻意不做拼音、编辑距离之类的近似匹配：匹配错了要能一眼看出为什么，
     * 猜来猜去的匹配在筛出意外结果时根本没法排查。</p>
     */
    public static boolean subgroupMatches(String filter, String itemSubgroup) {
        if (filter == null || filter.isBlank()) {
            return true;
        }
        if (itemSubgroup == null || itemSubgroup.isBlank()) {
            return false;
        }
        String wanted = normalizeSubgroupName(filter);
        String actual = normalizeSubgroupName(itemSubgroup);
        if (wanted.equals(actual)) {
            return true;
        }
        return (wanted.length() >= 2 && actual.contains(wanted))
                || (actual.length() >= 2 && wanted.contains(actual));
    }

    /** 比对前统一去掉所有空白并转小写：mikan 的字幕组名里空格位置并不统一 */
    private static String normalizeSubgroupName(String value) {
        return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /**
     * 语言筛选。
     *
     * <p>直接用 contains 会很别扭：「简繁」这种双语种资源，用户按「简体」筛时应当命中，
     * 但字符串上并不包含「简体」。所以这里把语言拆成「简 / 繁 / 日」三个脚本标记做集合包含判断，
     * 用户要 简体，则资源必须提供简体（简繁、简日 都满足）。</p>
     */
    public boolean languageMatches(String filter, String itemLanguage) {
        if (itemLanguage == null || itemLanguage.isBlank()) {
            return false;
        }
        Set<String> wanted = scriptsOf(filter);
        Set<String> provided = scriptsOf(itemLanguage);
        if (wanted.isEmpty()) {
            return itemLanguage.contains(filter);
        }
        return provided.containsAll(wanted);
    }

    private Set<String> scriptsOf(String language) {
        Set<String> scripts = new HashSet<>();
        if (language.contains("简")) {
            scripts.add("简");
        }
        if (language.contains("繁")) {
            scripts.add("繁");
        }
        if (language.contains("日")) {
            scripts.add("日");
        }
        return scripts;
    }

    /**
     * 排序。
     *
     * <p>注意 {@code seeders} 这一档：mikan 的 RSS 与页面都不提供做种数，
     * 所以按 seeders 排序时退化为按发布时间倒序，并在日志里留痕，
     * 避免前端以为自己拿到了真实的做种数排序结果。</p>
     */
    private void sortItems(List<MikanRssItem> items, String sort) {
        String key = sort == null ? "date" : sort.toLowerCase(Locale.ROOT);
        Comparator<MikanRssItem> comparator = switch (key) {
            case "size" -> Comparator.comparing(MikanRssItem::getSizeBytes,
                    Comparator.nullsLast(Comparator.reverseOrder()));
            case "seeders" -> {
                log.debug("mikan 不提供做种数，seeders 排序退化为按发布时间倒序");
                yield Comparator.comparing(MikanRssItem::getPublishedAt,
                        Comparator.nullsLast(Comparator.reverseOrder()));
            }
            default -> Comparator.comparing(MikanRssItem::getPublishedAt,
                    Comparator.nullsLast(Comparator.reverseOrder()));
        };
        // 时间相同时按体积兜底，保证分页结果稳定（否则同一页可能重复/漏项）
        items.sort(comparator.thenComparing(MikanRssItem::getSizeBytes,
                Comparator.nullsLast(Comparator.reverseOrder())));
    }

    public List<ResourceDTO> toDtoList(List<MikanRssItem> items) {
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }
        Set<String> hashes = items.stream()
                .map(MikanRssItem::getInfoHash)
                .filter(java.util.Objects::nonNull)
                .map(hash -> hash.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        Set<String> inLibrary = new HashSet<>();
        if (!hashes.isEmpty()) {
            episodeMapper.selectList(new LambdaQueryWrapper<Episode>()
                            .select(Episode::getTorrentHash)
                            .in(Episode::getTorrentHash, hashes))
                    .forEach(episode -> {
                        if (episode.getTorrentHash() != null) {
                            inLibrary.add(episode.getTorrentHash().toLowerCase(Locale.ROOT));
                        }
                    });
        }
        List<ResourceDTO> result = new ArrayList<>(items.size());
        for (MikanRssItem item : items) {
            result.add(toDto(item, inLibrary));
        }
        return result;
    }

    public ResourceDTO toDto(MikanRssItem item, Set<String> inLibrary) {
        ResourceDTO dto = new ResourceDTO();
        dto.setInfoHash(item.getInfoHash());
        dto.setTitle(item.getRawTitle());
        dto.setSubgroup(item.getSubgroup());
        dto.setEpisodeNo(item.getEpisodeNo());
        dto.setEpisodeRange(item.getEpisodeRange());
        dto.setLanguage(item.getLanguage());
        dto.setResolution(item.getResolution());
        dto.setFormat(item.getFormat());
        dto.setSizeBytes(item.getSizeBytes());
        dto.setSizeText(MikanTitleParser.formatSize(item.getSizeBytes()));
        dto.setPublishedAt(item.getPublishedAt());
        dto.setEpisodeUrl(item.getEpisodeUrl());
        dto.setTorrentUrl(item.getTorrentUrl());
        dto.setInLibrary(item.getInfoHash() != null
                && inLibrary.contains(item.getInfoHash().toLowerCase(Locale.ROOT)));
        return dto;
    }

    /** DTO 里展示用的集数文本：单集显示 "12"，合集显示 "01-13" */
    public static String episodeText(BigDecimal episodeNo, String episodeRange) {
        if (episodeRange != null && !episodeRange.isBlank()) {
            return episodeRange;
        }
        return episodeNo == null ? null : episodeNo.stripTrailingZeros().toPlainString();
    }

    private String cacheKeyOf(String keyword) {
        // 关键词里可能有中文和特殊字符，Base64 之后作为 Redis key 一定安全
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(keyword.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    private String readCache(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (Exception e) {
            log.warn("读取资源缓存失败（降级为直连 mikan）：{}", e.getMessage());
            return null;
        }
    }

    private void writeCache(String key, List<MikanRssItem> items) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(items), CACHE_TTL);
        } catch (Exception e) {
            log.warn("写入资源缓存失败（不影响本次返回）：{}", e.getMessage());
        }
    }
}
