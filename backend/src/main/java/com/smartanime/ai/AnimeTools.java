package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.BizException;
import com.smartanime.common.PageResult;
import com.smartanime.dto.AnimeDTO;
import com.smartanime.dto.DownloadRequest;
import com.smartanime.dto.DownloadTaskDTO;
import com.smartanime.dto.PlayResultDTO;
import com.smartanime.dto.ResourceDTO;
import com.smartanime.service.AnimeService;
import com.smartanime.service.DownloadService;
import com.smartanime.service.PlayService;
import com.smartanime.service.ResourceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 暴露给大模型的工具集，对应规格文档 4.7 的工具清单。
 *
 * <p>设计取舍：所有工具返回<b>紧凑 JSON 字符串</b>而不是领域对象。
 * 直接返回对象会让 Spring AI 把整个 DTO（含 null 字段、内部 id）序列化进上下文，
 * 既浪费 token 又容易让模型抓错重点；手动挑选字段后，模型看到的就是它做决策真正需要的那些。</p>
 *
 * <p>另一个必须做的自我保护是「截断」：mikan 一次搜索最多返回 100 条，
 * 如果原样塞进上下文，几条工具调用就能把窗口顶满，模型反而会开始胡说。
 * 所以搜索类工具硬性限制返回条数，并在结果里明确告知被截断了。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnimeTools {

    /** 单次搜索结果回传给模型的最大条数 */
    private static final int SEARCH_RESULT_LIMIT = 12;

    /** 单次下载状态回传给模型的最大条数 */
    private static final int DOWNLOAD_RESULT_LIMIT = 20;

    private final ResourceService resourceService;
    private final DownloadService downloadService;
    private final AnimeService animeService;
    private final PlayService playService;
    private final ObjectMapper objectMapper;

    @Tool(name = "searchResources",
            description = "在蜜柑计划(mikan)搜索番剧资源。返回候选资源的 infoHash、标题、字幕组、集数、"
                    + "语言、分辨率、体积。用户想找番、想下载时先调用本工具拿到 infoHash。")
    public String searchResources(
            @ToolParam(description = "搜索关键词，通常是番剧的中文名，例如：葬送的芙莉莲") String keyword,
            @ToolParam(description = "分辨率偏好，例如 1080p、2160p；不确定就留空", required = false) String resolution,
            @ToolParam(description = "语言偏好，例如 简体、繁体、简繁；不确定就留空", required = false) String language,
            @ToolParam(description = "字幕组名称，例如 喵萌奶茶屋；不确定就留空", required = false) String subgroup) {
        try {
            // 取前 3 页的第一页即可：按发布时间倒序，最新资源对用户最有意义
            PageResult<ResourceDTO> page = resourceService.search(
                    keyword, resolution, language, subgroup, "date", 1, SEARCH_RESULT_LIMIT);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("keyword", keyword);
            payload.put("total", page.getTotal());
            payload.put("returned", page.getList().size());
            if (page.getTotal() > page.getList().size()) {
                payload.put("note", "结果过多，仅返回最新 " + page.getList().size() + " 条，可让用户补充筛选条件");
            }
            List<Map<String, Object>> items = new ArrayList<>();
            for (ResourceDTO dto : page.getList()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("infoHash", dto.getInfoHash());
                item.put("title", dto.getTitle());
                item.put("subgroup", dto.getSubgroup());
                item.put("episode", ResourceService.episodeText(dto.getEpisodeNo(), dto.getEpisodeRange()));
                item.put("language", dto.getLanguage());
                item.put("resolution", dto.getResolution());
                item.put("format", dto.getFormat());
                item.put("size", dto.getSizeText());
                item.put("inLibrary", dto.getInLibrary());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("搜索失败", e);
        }
    }

    @Tool(name = "downloadResource",
            description = "把指定的资源提交到 qBittorrent 下载。infoHash 必须来自 searchResources 的返回结果。")
    public String downloadResource(
            @ToolParam(description = "资源的 infoHash，来自 searchResources 结果") String infoHash,
            @ToolParam(description = "把该资源归到哪部番剧的 ID；不确定就留空，留空后不会自动入库",
                    required = false) Long animeId) {
        try {
            DownloadRequest request = new DownloadRequest();
            request.setInfoHash(infoHash);
            request.setAnimeId(animeId);
            var submitted = downloadService.submit(request);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("torrentHash", submitted.getTorrentHash());
            payload.put("taskId", submitted.getTaskId());
            payload.put("message", submitted.getMessage());
            return toJson(payload);
        } catch (Exception e) {
            return error("提交下载失败", e);
        }
    }

    @Tool(name = "listLibrary",
            description = "查询用户的番剧库。返回番剧 ID、名称、观看状态、已看集数/总集数。"
                    + "用户问「我有哪些番」「在看什么」时调用。")
    public String listLibrary(
            @ToolParam(description = "观看状态过滤：WATCHING/COMPLETED/PAUSED/DROPPED/PLANNED；不筛就留空",
                    required = false) String status) {
        try {
            PageResult<AnimeDTO> page = animeService.list(null, status, 1, 30);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("total", page.getTotal());
            List<Map<String, Object>> items = new ArrayList<>();
            for (AnimeDTO dto : page.getList()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("animeId", dto.getId());
                item.put("title", dto.getTitle());
                item.put("originalTitle", dto.getOriginalTitle());
                item.put("status", dto.getStatus());
                item.put("episodes", dto.getEpisodeCount());
                item.put("watched", dto.getWatchedCount());
                item.put("totalEpisodes", dto.getTotalEpisodes());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("查询番剧库失败", e);
        }
    }

    @Tool(name = "playEpisode",
            description = "用 PotPlayer 播放某部番剧的某一集。需要番剧 ID 与集数。")
    public String playEpisode(
            @ToolParam(description = "番剧 ID，来自 listLibrary 结果") Long animeId,
            @ToolParam(description = "集数，例如 12 或 12.5") Double episodeNo) {
        try {
            BigDecimal no = BigDecimal.valueOf(episodeNo);
            PlayResultDTO result = playService.playByAnimeAndEpisode(animeId, no);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", result.getSuccess());
            payload.put("playerPath", result.getPlayerPath());
            payload.put("filePath", result.getFilePath());
            payload.put("message", result.getMessage());
            return toJson(payload);
        } catch (Exception e) {
            return error("播放失败", e);
        }
    }

    @Tool(name = "getDownloadStatus",
            description = "查询当前所有下载任务的进度、速度、状态与是否已入库。")
    public String getDownloadStatus() {
        try {
            List<DownloadTaskDTO> tasks = downloadService.list();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("count", tasks.size());
            List<Map<String, Object>> items = new ArrayList<>();
            for (DownloadTaskDTO task : tasks) {
                if (items.size() >= DOWNLOAD_RESULT_LIMIT) {
                    break;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", task.getName());
                item.put("state", task.getStateText());
                item.put("progressPercent", task.getProgress() == null
                        ? 0 : Math.round(task.getProgress() * 100));
                item.put("sizeText", com.smartanime.client.MikanTitleParser.formatSize(task.getSizeBytes()));
                item.put("speedBytesPerSec", task.getDownloadSpeed());
                item.put("etaSeconds", task.getEta());
                item.put("imported", task.getImported());
                items.add(item);
            }
            payload.put("items", items);
            return toJson(payload);
        } catch (Exception e) {
            return error("查询下载状态失败", e);
        }
    }

    /**
     * 把工具执行失败也变成一段「模型能读懂的结果」而不是抛异常。
     *
     * <p>抛异常会让整轮对话直接中断，而把错误文本交回模型，它还能向用户解释
     * 「刚才搜索失败了，可能是 mikan 被限流」或者换个关键词重试——体验差别很大。</p>
     */
    private String error(String action, Exception e) {
        String message = e instanceof BizException ? e.getMessage() : action + "：" + e.getMessage();
        log.warn("AI 工具执行失败 - {}：{}", action, message);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", false);
        payload.put("error", message);
        return toJson(payload);
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"结果序列化失败\"}";
        }
    }
}
