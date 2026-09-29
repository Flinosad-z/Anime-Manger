package com.smartanime.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartanime.client.MikanClient;
import com.smartanime.common.BizException;
import com.smartanime.dto.DownloadRequest;
import com.smartanime.dto.MikanBangumiDetail;
import com.smartanime.dto.MikanRssItem;
import com.smartanime.dto.SubscriptionDTO;
import com.smartanime.dto.SubscriptionSaveRequest;
import com.smartanime.entity.Anime;
import com.smartanime.entity.Subscription;
import com.smartanime.mapper.AnimeMapper;
import com.smartanime.mapper.SubscriptionMapper;
import com.smartanime.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 订阅追番业务逻辑。
 *
 * <p>核心是「增量」：每轮检查只处理上次没见过的条目。没有增量判断的话，
 * 每 6 小时就会把整个番组的历史集数重新提交一遍下载，qBittorrent 会被塞满重复任务。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private final SubscriptionMapper subscriptionMapper;
    private final AnimeMapper animeMapper;
    private final MikanClient mikanClient;
    private final ResourceService resourceService;
    private final DownloadService downloadService;
    private final AppProperties properties;

    // ------------------------------------------------------------------
    // CRUD
    // ------------------------------------------------------------------

    public List<SubscriptionDTO> list() {
        List<Subscription> subscriptions = subscriptionMapper.selectList(
                new LambdaQueryWrapper<Subscription>().orderByDesc(Subscription::getCreatedAt));

        // 一次查出所有相关番剧标题，避免每条订阅查一次库
        Map<Long, String> titles = animeTitles(subscriptions.stream()
                .map(Subscription::getAnimeId)
                .toList());

        return subscriptions.stream()
                .map(subscription -> toDto(subscription, titles))
                .toList();
    }

    @Transactional
    public SubscriptionDTO create(SubscriptionSaveRequest request) {
        Subscription subscription = new Subscription();
        applyRequest(subscription, request);
        subscription.setAutoDownload(request.getAutoDownload() == null || request.getAutoDownload());
        subscription.setEnabled(request.getEnabled() == null || request.getEnabled());
        subscriptionMapper.insert(subscription);
        return toDto(subscription);
    }

    @Transactional
    public SubscriptionDTO update(Long id, SubscriptionSaveRequest request) {
        Subscription subscription = getOrThrow(id);
        applyRequest(subscription, request);
        if (request.getAutoDownload() != null) {
            subscription.setAutoDownload(request.getAutoDownload());
        }
        if (request.getEnabled() != null) {
            subscription.setEnabled(request.getEnabled());
        }
        subscriptionMapper.updateById(subscription);
        return toDto(subscription);
    }

    @Transactional
    public void delete(Long id) {
        getOrThrow(id);
        subscriptionMapper.deleteById(id);
    }

    private void applyRequest(Subscription subscription, SubscriptionSaveRequest request) {
        // 字幕组名要发一次 mikan 请求才能拿到，所以只在这两个字段真的变了时才去解析：
        // 否则用户每改一次「是否自动下载」，都要陪着等一次 mikan（主站被墙时是十几秒）
        boolean subgroupChanged = !Objects.equals(subscription.getSubgroupId(), request.getSubgroupId())
                || !Objects.equals(subscription.getMikanBangumiId(), request.getMikanBangumiId());

        subscription.setAnimeId(request.getAnimeId());
        subscription.setMikanBangumiId(request.getMikanBangumiId());
        subscription.setSubgroupId(request.getSubgroupId());
        subscription.setKeyword(request.getKeyword());
        subscription.setResolutionPrefer(request.getResolutionPrefer());
        subscription.setLanguagePrefer(request.getLanguagePrefer());

        if (subgroupChanged) {
            subscription.setSubgroupName(
                    resolveSubgroupName(request.getMikanBangumiId(), request.getSubgroupId()));
        }
    }

    /**
     * 把字幕组 ID 解析成名字。
     *
     * <p>严格 best-effort：mikan 不通、番组页改版、该组已不在列表里，都只返回 null，
     * **绝不让保存订阅失败**。这个名字只是列表上的一个标签，不值得拿保存功能去换。</p>
     */
    private String resolveSubgroupName(Integer mikanBangumiId, Integer subgroupId) {
        if (mikanBangumiId == null || subgroupId == null) {
            return null;
        }
        try {
            return mikanClient.fetchBangumiDetail(mikanBangumiId).getSubgroups().stream()
                    .filter(group -> subgroupId.equals(group.getSubgroupId()))
                    .map(MikanBangumiDetail.MikanSubgroup::getName)
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.debug("字幕组名称解析失败，订阅仍会保存：subgroupId={} - {}", subgroupId, e.getMessage());
            return null;
        }
    }

    /** 批量查番剧标题：id → title，查不到的 id 直接不出现在结果里 */
    private Map<Long, String> animeTitles(List<Long> animeIds) {
        List<Long> distinct = animeIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> titles = new LinkedHashMap<>();
        for (Anime anime : animeMapper.selectBatchIds(distinct)) {
            titles.put(anime.getId(), anime.getTitle());
        }
        return titles;
    }

    public Subscription getOrThrow(Long id) {
        Subscription subscription = id == null ? null : subscriptionMapper.selectById(id);
        if (subscription == null) {
            throw BizException.notFound("订阅不存在：" + id);
        }
        return subscription;
    }

    // ------------------------------------------------------------------
    // 检查
    // ------------------------------------------------------------------

    /**
     * 立即检查某个订阅，对应 POST /api/subscriptions/{id}/check。
     *
     * @return 本轮发现的新集数量
     */
    @Transactional
    public Map<String, Object> check(Long id) {
        Subscription subscription = getOrThrow(id);
        List<MikanRssItem> matched = fetchMatched(subscription);
        List<MikanRssItem> fresh = pickNewItems(subscription, matched);

        int downloaded = 0;
        int skipped = 0;
        for (MikanRssItem item : fresh) {
            boolean shouldDownload = Boolean.TRUE.equals(subscription.getAutoDownload());
            if (!shouldDownload || downloadService.alreadySubmitted(item.getInfoHash())) {
                skipped++;
                continue;
            }
            try {
                resourceService.persist(item, "RSS");
                DownloadRequest request = new DownloadRequest();
                downloadService.submit(request);
                downloaded++;
            } catch (Exception e) {
                // 单个条目失败（比如 mikan 限流）不应该影响其余条目
                log.warn("订阅自动下载失败：{}：{}", item.getInfoHash(), e.getMessage());
            }
        }

        updateSeenState(subscription, matched);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subscriptionId", id);
        result.put("matched", matched.size());
        result.put("newEpisodes", fresh.size());
        result.put("downloaded", downloaded);
        result.put("skipped", skipped);
        result.put("items", fresh.stream().map(item -> resourceService.toDto(item, java.util.Set.of())).toList());
        return result;
    }

    /**
     * 定时检查全部启用的订阅。
     *
     * <p>cron 从 app.subscription.cron 读取，默认每 6 小时一轮；
     * enabled=false 时直接返回，用配置而不是注释掉注解来控制，方便用户自己开关。</p>
     *
     * <p><b>这里不能写 initialDelay。</b>cron 触发器不支持它，Spring 会在启动期
     * 直接抛 {@code 'initialDelay' not supported for cron triggers}，整个应用起不来。
     * 而 cron 本身就是「到点才跑」，首次执行天然不在启动瞬间，本来也不需要它。
     * 这一条由 {@code ScheduledAnnotationTest} 守着 —— 单元测试不加载完整上下文，
     * 只有真正把应用跑起来才会暴露，所以值得一个专门的测试。</p>
     */
    @Scheduled(cron = "${app.subscription.cron:0 0 */6 * * ?}")
    public void checkAll() {
        if (!properties.getSubscription().isEnabled()) {
            log.debug("订阅定时任务未启用，跳过本轮检查");
            return;
        }
        List<Subscription> enabled = subscriptionMapper.selectList(new LambdaQueryWrapper<Subscription>()
                .eq(Subscription::getEnabled, true));
        if (enabled.isEmpty()) {
            return;
        }
        log.info("开始检查 {} 个启用的订阅", enabled.size());
        for (Subscription subscription : enabled) {
            try {
                check(subscription.getId());
            } catch (Exception e) {
                log.warn("订阅检查失败：{}：{}", subscription.getId(), e.getMessage());
            }
        }
    }

    /**
     * 拉取并按偏好过滤 RSS 条目。
     *
     * <p>过滤维度是「关键词 OR、分辨率 AND、语言 AND」：关键词是用户手动列的候选，
     * 命中任一即可；分辨率和语言是硬性偏好，必须都满足。</p>
     */
    public List<MikanRssItem> fetchMatched(Subscription subscription) {
        List<MikanRssItem> items = mikanClient.bangumiRss(
                subscription.getMikanBangumiId(), subscription.getSubgroupId());
        List<MikanRssItem> matched = new ArrayList<>();
        for (MikanRssItem item : items) {
            if (matchesKeyword(subscription.getKeyword(), item.getRawTitle())
                    && matchesPreference(subscription.getResolutionPrefer(), item.getResolution(), true)
                    && matchesPreference(subscription.getLanguagePrefer(), item.getLanguage(), false)) {
                matched.add(item);
            }
        }
        return matched;
    }

    private boolean matchesKeyword(String keyword, String title) {
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        if (title == null) {
            return false;
        }
        String lower = title.toLowerCase(Locale.ROOT);
        for (String token : keyword.split("[,，]")) {
            String trimmed = token.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty() && lower.contains(trimmed)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesPreference(String prefer, String actual, boolean exact) {
        if (prefer == null || prefer.isBlank()) {
            return true;
        }
        if (actual == null || actual.isBlank()) {
            return false;
        }
        return exact ? prefer.trim().equalsIgnoreCase(actual.trim())
                : resourceService.languageMatches(prefer.trim(), actual);
    }

    /**
     * 挑出本轮的新条目。
     *
     * <p>增量依据优先用 lastSeenInfohash：RSS 是按发布时间倒序的，
     * 找到上次见过的那条，它之前的都是新的。这样即使用户几天没开机，
     * 中间更新的集数也不会漏。</p>
     *
     * <p>找不到锚点（比如上次见过的那条被 mikan 删了）时退回按时间比较，
     * 两者都没有（首次检查）则<b>只记录状态、不下载</b>——否则新建一个订阅
     * 会瞬间把整季 20 多集全部提交下载，这不是用户想要的结果。</p>
     */
    private List<MikanRssItem> pickNewItems(Subscription subscription, List<MikanRssItem> matched) {
        if (matched.isEmpty()) {
            return List.of();
        }
        String anchor = subscription.getLastSeenInfohash();
        if (anchor == null || anchor.isBlank()) {
            if (subscription.getLastCheckAt() == null) {
                log.info("订阅 {} 首次检查，仅记录状态不自动下载", subscription.getId());
                return List.of();
            }
            LocalDateTime since = subscription.getLastCheckAt();
            return matched.stream()
                    .filter(item -> item.getPublishedAt() != null && item.getPublishedAt().isAfter(since))
                    .toList();
        }
        List<MikanRssItem> fresh = new ArrayList<>();
        for (MikanRssItem item : matched) {
            if (anchor.equalsIgnoreCase(item.getInfoHash())) {
                return fresh;
            }
            fresh.add(item);
        }
        // 锚点已经不在 RSS 里了，退回时间比较
        if (subscription.getLastCheckAt() != null) {
            LocalDateTime since = subscription.getLastCheckAt();
            return matched.stream()
                    .filter(item -> item.getPublishedAt() != null && item.getPublishedAt().isAfter(since))
                    .toList();
        }
        return fresh;
    }

    /** 记录本轮见过的状态；锚点取过滤后列表里最新的一条 */
    private void updateSeenState(Subscription subscription, List<MikanRssItem> matched) {
        subscription.setLastCheckAt(LocalDateTime.now());
        if (!matched.isEmpty()) {
            subscription.setLastSeenInfohash(matched.get(0).getInfoHash());
        }
        subscriptionMapper.updateById(subscription);
    }

    // ------------------------------------------------------------------
    // 展示
    // ------------------------------------------------------------------

    public SubscriptionDTO toDto(Subscription subscription) {
        Map<Long, String> titles = subscription.getAnimeId() == null
                ? Map.of()
                : animeTitles(List.of(subscription.getAnimeId()));
        return toDto(subscription, titles);
    }

    /** 复用一个已查好的「番剧 id → 标题」映射，列表接口走这个重载 */
    private SubscriptionDTO toDto(Subscription subscription, Map<Long, String> animeTitles) {
        SubscriptionDTO dto = new SubscriptionDTO();
        dto.setId(subscription.getId());
        dto.setAnimeId(subscription.getAnimeId());
        if (subscription.getAnimeId() != null) {
            dto.setAnimeTitle(animeTitles.get(subscription.getAnimeId()));
        }
        dto.setMikanBangumiId(subscription.getMikanBangumiId());
        dto.setSubgroupId(subscription.getSubgroupId());
        dto.setSubgroupName(subscription.getSubgroupName());
        dto.setKeyword(subscription.getKeyword());
        dto.setResolutionPrefer(subscription.getResolutionPrefer());
        dto.setLanguagePrefer(subscription.getLanguagePrefer());
        dto.setAutoDownload(subscription.getAutoDownload());
        dto.setEnabled(subscription.getEnabled());
        dto.setLastCheckAt(subscription.getLastCheckAt());
        // 对外契约字段名是 lastSeenHash，库内列名是 last_seen_infohash，映射只在这里发生
        dto.setLastSeenHash(subscription.getLastSeenInfohash());
        return dto;
    }
}
