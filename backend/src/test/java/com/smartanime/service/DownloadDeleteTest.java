package com.smartanime.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.smartanime.client.QBittorrentClient;
import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import com.smartanime.dto.QbTorrent;
import com.smartanime.entity.DownloadTask;
import com.smartanime.entity.Episode;
import com.smartanime.mapper.DownloadTaskMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 守住「后端说删除成功，qBittorrent 里其实没删」这个谎。
 *
 * <p>改这一块之前，{@code DownloadService.delete} 把 qBittorrent 抛出的异常整个吃掉，
 * 然后照样删掉本地那条记录并返回成功。而下载页的列表是从数据库读的，所以库里那行一没，
 * 页面上任务就消失了 —— 看起来删干净了，qBittorrent 里的任务和磁盘上的文件一动没动，
 * 而且那条记录再也不会被任何地方管理到，成了孤儿。</p>
 *
 * <p>更要命的是这个 catch 把证据一起销毁了：出错原因只剩一行 warn 日志，
 * 用户看到的现象是「明明说删了却没删」，根本无从判断是自己点错了还是程序坏了。</p>
 *
 * <p>所以这里守的是**结论方向**，和 {@code DownloadImportMessageTest} 同一类：
 * 没删成功就不能报成功，而且失败时本地记录必须留着，否则用户连重试的入口都没有。</p>
 *
 * <p><b>写这个测试时踩到的坑，记在这里免得下次重踩：</b>{@code BaseMapper} 有两个
 * {@code deleteById} 重载（{@code Serializable} 和实体类型），而 {@code any()} 是泛型的，
 * 重载解析会静默选中实体那个 —— 于是 {@code verify(mapper, never()).deleteById(any())}
 * 检查的是一个根本不会被调用的方法，<b>永远不会失败，等于没写</b>。
 * 所以下面一律显式写 {@code any(Serializable.class)}。这类「测试看着有、其实没在守」的问题
 * 只有变异验证能发现：把被守的代码改坏，看它到底响不响。</p>
 */
class DownloadDeleteTest {

    private static final String HASH = "f8651444a2c0b3ff7e3da3cbd75da58ef5f09e19";

    /**
     * 补上 MyBatis-Plus 的实体表缓存。
     *
     * <p>{@code LambdaQueryWrapper} 要靠这张缓存把 {@code DownloadTask::getInfohash}
     * 解析成列名，平时由 MyBatis-Plus 在注册 mapper 时建好。这里是纯单测、没有 Spring 上下文，
     * 不补的话一构造 wrapper 就抛「can not find lambda cache for this entity」——
     * 那跟被测逻辑无关，卡的只是「查这条记录在不在库里」。</p>
     */
    @BeforeAll
    static void initTableInfoCache() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), DownloadTask.class);
    }

    private QBittorrentClient qb;
    private DownloadTaskMapper tasks;
    private EpisodeService episodes;
    private DownloadService service;

    @BeforeEach
    void setUp() {
        qb = mock(QBittorrentClient.class);
        tasks = mock(DownloadTaskMapper.class);
        episodes = mock(EpisodeService.class);

        service = new DownloadService(qb, tasks, mock(ResourceService.class), episodes,
                mock(AnimeService.class), new AppProperties());

        when(tasks.selectOne(any())).thenReturn(task());
        // 必须是**非空**的：下面好几条断言是「绝不能调用 updateRaw」，若这里给空列表，
        // markEpisodesMissing 遍历空集合自然什么都不会调，那些断言就成了永远不响的摆设
        // ——变异验证（把标 MISSING 提到确认之前）当时就是这么溜过去的
        when(episodes.listEntitiesByTorrentHash(anyString())).thenReturn(List.of(episode()));
    }

    // ------------------------------------------------------------------
    // 删除：只有回查确认任务真的没了，才算成功
    // ------------------------------------------------------------------

    @Test
    @DisplayName("qBittorrent 返回成功但任务还在：报失败，本地记录保留")
    void silentSuccessFromQbittorrentMustNotBeReportedAsDeleted() {
        // 这就是「静默 200」：接口不报错，但 qBittorrent 什么也没删
        // （它遇到不认识的 hash 就是直接忽略）。光看状态码永远发现不了
        when(qb.listTorrents(HASH)).thenReturn(List.of(torrent()));

        assertThatThrownBy(() -> service.delete(HASH, true))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("本地记录已保留")
                .hasMessageContaining("仍然存在");

        verify(tasks, never()).deleteById(any(Serializable.class));
    }

    @Test
    @DisplayName("qBittorrent 报错且任务还在：报失败，本地记录保留")
    void qbittorrentFailureKeepsLocalRecord() {
        doThrow(BizException.external("连接 qBittorrent 失败：http://127.0.0.1:8081"))
                .when(qb).deleteTorrents(anyList(), anyBoolean());
        when(qb.listTorrents(HASH)).thenReturn(List.of(torrent()));

        assertThatThrownBy(() -> service.delete(HASH, false))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("本地记录已保留");

        verify(tasks, never()).deleteById(any(Serializable.class));
    }

    @Test
    @DisplayName("确认不了（qBittorrent 连不上）：报失败，且不能说成「任务仍在」")
    void unverifiableMustNotClaimTheTorrentStillExists() {
        doThrow(BizException.external("连接 qBittorrent 失败")).when(qb).deleteTorrents(anyList(), anyBoolean());
        when(qb.listTorrents(HASH)).thenThrow(BizException.external("连接 qBittorrent 失败"));

        // 说「任务仍然存在」是编事实：我们根本没查到。不知道就说不知道，
        // 否则用户会去 qBittorrent 里找一个可能已经不存在的任务
        assertThatThrownBy(() -> service.delete(HASH, false))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("无法确认")
                .hasMessageContaining("本地记录已保留")
                .hasMessageNotContaining("仍然存在");

        verify(tasks, never()).deleteById(any(Serializable.class));
    }

    @Test
    @DisplayName("回查确认任务已消失：算成功，清理本地记录")
    void confirmedDeletionCleansUpLocalRecord() {
        when(qb.listTorrents(HASH)).thenReturn(List.of());

        assertThatCode(() -> service.delete(HASH, false)).doesNotThrowAnyException();

        verify(tasks).deleteById(any(Serializable.class));
    }

    @Test
    @DisplayName("qBittorrent 里本来就没有这个任务：照样算成功，不卡住用户")
    void alreadyAbsentTorrentStillSucceeds() {
        // 删除请求报错（qBittorrent 对不存在的 hash 视情况报错），但回查确认它确实不在 ——
        // 用户的本意「让这条记录消失」已经达成，不该因为一个错误提示卡住
        doThrow(BizException.external("qBittorrent 返回 HTTP 404")).when(qb).deleteTorrents(anyList(), anyBoolean());
        when(qb.listTorrents(HASH)).thenReturn(List.of());

        assertThatCode(() -> service.delete(HASH, false)).doesNotThrowAnyException();

        verify(tasks).deleteById(any(Serializable.class));
    }

    @Test
    @DisplayName("确认删掉之后，才把剧集标成 MISSING")
    void episodesGoMissingOnlyAfterDeletionIsConfirmed() {
        when(qb.listTorrents(HASH)).thenReturn(List.of());

        service.delete(HASH, true);

        // 文件真的被删了，剧集必须回到 MISSING，否则点播放会报「文件不存在」
        verify(episodes).updateRaw(any());
    }

    @Test
    @DisplayName("没删成功时，绝不能把剧集标成 MISSING —— 文件还在磁盘上")
    void episodesKeepTheirStatusWhenDeletionFailed() {
        when(qb.listTorrents(HASH)).thenReturn(List.of(torrent()));

        assertThatThrownBy(() -> service.delete(HASH, true)).isInstanceOf(BizException.class);

        // 这是同一个谎的另一半：文件没删却把剧集标成 MISSING，点播放报「文件不存在」，
        // 用户会以为文件被自己删掉了
        verify(episodes, never()).updateRaw(any());
    }

    // ------------------------------------------------------------------
    // 只清本地记录（qBittorrent 不可用时的出口）
    // ------------------------------------------------------------------

    @Test
    @DisplayName("只清本地记录：完全不碰 qBittorrent，也不动剧集状态")
    void forgetNeverTouchesQbittorrent() {
        service.forget(HASH);

        verifyNoInteractions(qb);
        verify(tasks).deleteById(any(Serializable.class));
        // 文件还在原地，剧集状态必须保持不动，否则点播放会报「文件不存在」
        verify(episodes, never()).updateRaw(any());
    }

    // ------------------------------------------------------------------
    // 组装
    // ------------------------------------------------------------------

    private DownloadTask task() {
        DownloadTask task = new DownloadTask();
        task.setId(1L);
        task.setInfohash(HASH);
        task.setImported(true);
        return task;
    }

    private QbTorrent torrent() {
        QbTorrent torrent = new QbTorrent();
        torrent.setHash(HASH);
        torrent.setName("[ANi] 魔都精兵的奴隸 - 12");
        return torrent;
    }

    private Episode episode() {
        Episode episode = new Episode();
        episode.setId(1L);
        episode.setAnimeId(2L);
        episode.setEpisodeNo(new BigDecimal("12"));
        episode.setTorrentHash(HASH);
        return episode;
    }
}
