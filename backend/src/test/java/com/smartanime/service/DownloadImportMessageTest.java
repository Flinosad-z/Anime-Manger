package com.smartanime.service;

import com.smartanime.dto.ImportResultDTO;
import com.smartanime.entity.DownloadTask;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 守住「同步入库 / 归类」的结果提示方向。
 *
 * <p>改这一块之前，下载页那句「已同步到剧集表」是前端写死的兜底文案：
 * 后端在「任务未关联番剧」时只打一句 debug 日志就返回，什么都没入库，
 * 而这个看起来像成功的提示会让人以为文件已经进库了 —— 然后去番剧详情页找，找不到，
 * 再去 qBittorrent 里怀疑种子，完全是白折腾。</p>
 *
 * <p>所以这里守两件事：跳过时必须说自己跳过了（{@code skipped=true}），
 * 以及跳过的文案里绝不能出现「已登记 N 集」这种成功措辞。</p>
 */
class DownloadImportMessageTest {

    @Test
    @DisplayName("未关联番剧：说清没入库，并指向「归类」")
    void noAnimeMustNotLookLikeSuccess() {
        String message = DownloadService.importMessage(null, 0, DownloadService.ImportSkip.NO_ANIME);

        assertThat(message).doesNotContain("已登记");
        assertThat(message).doesNotContain("已同步");
        // 要给出下一步动作，否则用户只知道失败了却不知道该干嘛
        assertThat(message).contains("归类");
    }

    @Test
    @DisplayName("正常入库：报出真实集数与番剧名")
    void successReportsRealNumbers() {
        String message = DownloadService.importMessage("葬送的芙莉莲", 12, DownloadService.ImportSkip.NONE);

        assertThat(message).contains("12");
        assertThat(message).contains("葬送的芙莉莲");
    }

    @Test
    @DisplayName("还没下完：既不报成功，也不把矛头指向番剧关联")
    void notCompletedSaysTheRealReason() {
        String message = DownloadService.importMessage("葬送的芙莉莲", 0, DownloadService.ImportSkip.NOT_COMPLETED);

        assertThat(message).doesNotContain("已登记");
        assertThat(message).contains("下载");
    }

    @Test
    @DisplayName("种子里没有视频：如实说，不报成功")
    void noVideoIsStatedPlainly() {
        String message = DownloadService.importMessage("葬送的芙莉莲", 0, DownloadService.ImportSkip.NO_VIDEO);

        assertThat(message).doesNotContain("已登记");
        assertThat(message).contains("视频");
    }

    @Test
    @DisplayName("重复入库：说明不会因改归属而自动迁移")
    void alreadyImportedMentionsNoMigration() {
        String message = DownloadService.importMessage("葬送的芙莉莲", 0,
                DownloadService.ImportSkip.ALREADY_IMPORTED);

        assertThat(message).doesNotContain("已登记");
        // 改归属后旧剧集不会自己搬走，这句必须说出来，否则又是一个「看起来做了其实没做」
        assertThat(message).contains("不会");
    }

    // ------------------------------------------------------------------
    // 结果对象：skipped 标志位与文案必须一致
    // ------------------------------------------------------------------

    @Test
    @DisplayName("未关联番剧：skipped=true 且集数为 0")
    void noAnimeProducesSkippedResult() {
        ImportResultDTO result = DownloadService.buildResult(
                task(null), null, 0, DownloadService.ImportSkip.NO_ANIME);

        assertThat(result.getSkipped()).isTrue();
        assertThat(result.getImportedEpisodes()).isZero();
        assertThat(result.getAnimeId()).isNull();
    }

    @Test
    @DisplayName("归类成功：skipped=false，带上番剧与集数")
    void classifiedImportProducesCountedResult() {
        ImportResultDTO result = DownloadService.buildResult(
                task(1L), "葬送的芙莉莲", 12, DownloadService.ImportSkip.NONE);

        assertThat(result.getSkipped()).isFalse();
        assertThat(result.getImportedEpisodes()).isEqualTo(12);
        assertThat(result.getAnimeId()).isEqualTo(1L);
        assertThat(result.getAnimeTitle()).isEqualTo("葬送的芙莉莲");
        assertThat(result.getTorrentHash()).isEqualTo("f8651444a2c0b3ff7e3da3cbd75da58ef5f09e19");
    }

    @ParameterizedTest
    @EnumSource(value = DownloadService.ImportSkip.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("除了 NONE，其余跳过原因一律 skipped=true 且文案不含成功措辞")
    void everySkipReasonIsHonest(DownloadService.ImportSkip skip) {
        ImportResultDTO result = DownloadService.buildResult(task(1L), "葬送的芙莉莲", 0, skip);

        assertThat(result.getSkipped()).as("跳过原因 %s 必须标记为 skipped", skip).isTrue();
        assertThat(result.getImportedEpisodes()).isZero();
        // 成功措辞不止一种写法。这里最初只查了「已登记」，把提示改回旧的
        // 「已同步到剧集表」时它是不会响的 —— 漏掉的那个词正是当初骗人的那句。
        assertThat(result.getMessage())
                .as("跳过原因 %s 的文案不能让用户以为入库成功了", skip)
                .isNotBlank()
                .doesNotContain("已登记")
                .doesNotContain("已同步")
                .doesNotContain("入库成功");
    }

    private DownloadTask task(Long animeId) {
        DownloadTask task = new DownloadTask();
        task.setInfohash("f8651444a2c0b3ff7e3da3cbd75da58ef5f09e19");
        task.setAnimeId(animeId);
        task.setImported(false);
        return task;
    }
}
