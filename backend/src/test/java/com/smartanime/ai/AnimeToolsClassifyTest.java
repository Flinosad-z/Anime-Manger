package com.smartanime.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.PageResult;
import com.smartanime.dto.AnimeDTO;
import com.smartanime.dto.DownloadTaskDTO;
import com.smartanime.dto.ImportResultDTO;
import com.smartanime.service.AnimeService;
import com.smartanime.service.DownloadService;
import com.smartanime.service.PlayService;
import com.smartanime.service.ResourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 守住「未归类」的判据，以及「同名不建第二部」。
 *
 * <p>判据这条已经在这个项目里坏过一次：后端按 state 判「下完了」，前端按 progress>=1 判，
 * 结果有文件没勾选的种子会停在 0.99x，后端愿意入库、前端却把按钮置灰，用户根本点不到。
 * 所以 AI 这条路必须走同一个 isCompleted，不能另写一套。</p>
 */
class AnimeToolsClassifyTest {

    private final DownloadService downloadService = mock(DownloadService.class);
    private final AnimeService animeService = mock(AnimeService.class);
    private final AnimeTools tools = new AnimeTools(
            mock(ResourceService.class), downloadService, animeService,
            mock(PlayService.class), new ObjectMapper(), new PendingActionService());

    private DownloadTaskDTO task(String hash, Long animeId, String state) {
        DownloadTaskDTO dto = new DownloadTaskDTO();
        dto.setTorrentHash(hash);
        dto.setName("[星空字幕组] 无职转生 / Mushoku Tensei [01-23合集][简日双语][1080P][MP4]");
        dto.setAnimeId(animeId);
        dto.setState(state);
        dto.setImported(false);
        return dto;
    }

    @Test
    @DisplayName("未归类 = 没有番剧 且 按 state 判定已下完（不是看进度百分比）")
    void unclassifiedUsesTheSameRuleAsTheFrontend() {
        when(downloadService.list()).thenReturn(List.of(
                task("aaa", null, "uploading"),      // 没归属、下完了 → 要
                task("bbb", 3L, "uploading"),        // 有归属 → 不要
                task("ccc", null, "downloading"),    // 没下完 → 不要
                task("ddd", null, "stalledUP")));    // 没归属、下完了 → 要

        String json = tools.listUnclassifiedDownloads();

        assertThat(json).contains("aaa").contains("ddd");
        assertThat(json).doesNotContain("bbb").doesNotContain("ccc");
    }

    @Test
    @DisplayName("创建番剧前先查重：库里有同名就不建第二部，把已有的 id 交回去")
    void createAnimeReusesExisting() {
        AnimeDTO existing = new AnimeDTO();
        existing.setId(7L);
        existing.setTitle("无职转生");
        PageResult<AnimeDTO> page = new PageResult<>();
        page.setTotal(1L);
        page.setList(List.of(existing));
        when(animeService.list(isNull(), isNull(), anyLong(), anyLong())).thenReturn(page);

        String json = tools.createAnime("无职转生", "Mushoku Tensei", null);

        verify(animeService, never()).create(any());
        assertThat(json).contains("\"animeId\":7").contains("\"duplicated\":true");
    }

    @Test
    @DisplayName("查重要忽略空白和大小写，但只认完全一样 —— 不能把《无职转生 第二季》当成同一部")
    void createAnimeNormalizesButDoesNotFuzzyMatch() {
        AnimeDTO existing = new AnimeDTO();
        existing.setId(7L);
        existing.setTitle("无职转生 第二季");
        PageResult<AnimeDTO> page = new PageResult<>();
        page.setTotal(1L);
        page.setList(List.of(existing));
        when(animeService.list(isNull(), isNull(), anyLong(), anyLong())).thenReturn(page);
        AnimeDTO created = new AnimeDTO();
        created.setId(9L);
        created.setTitle("无职转生");
        when(animeService.create(any())).thenReturn(created);

        String json = tools.createAnime(" 无职转生 ", null, null);

        verify(animeService, times(1)).create(any());
        assertThat(json).contains("\"animeId\":9").contains("\"duplicated\":false");
    }

    @Test
    @DisplayName("入库结果照抄后端那句话，不自己编「已登记 N 集」")
    void classifyPassesThroughTheHonestMessage() {
        ImportResultDTO result = new ImportResultDTO();
        result.setTorrentHash("aaa");
        result.setAnimeId(7L);
        result.setAnimeTitle("无职转生");
        result.setImportedEpisodes(0);
        result.setSkipped(true);
        result.setMessage("任务还没下载完成，这次没有登记剧集。");
        when(downloadService.classify("aaa", 7L)).thenReturn(result);

        String json = tools.classifyDownload("aaa", 7L);

        assertThat(json).contains("任务还没下载完成，这次没有登记剧集。");
    }
}
