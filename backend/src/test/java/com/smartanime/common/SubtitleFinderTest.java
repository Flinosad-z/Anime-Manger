package com.smartanime.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 守着规格 4.2「外接字幕的发现」那条规则：
 * 同目录、主名相同（忽略大小写）、扩展名按优先级取第一个命中，且**不递归**。
 */
class SubtitleFinderTest {

    @TempDir
    Path dir;

    private String video(String name) throws IOException {
        Path p = dir.resolve(name);
        Files.writeString(p, "x");
        return p.toString();
    }

    private void touch(String name) throws IOException {
        Files.writeString(dir.resolve(name), "s");
    }

    @Test
    void 同名的ass字幕能命中() throws IOException {
        String video = video("EP01.mkv");
        touch("EP01.ass");
        String found = SubtitleFinder.find(video);
        assertNotNull(found, "同目录下有同名 .ass 时必须命中");
        assertEquals("EP01.ass", Path.of(found).getFileName().toString());
    }

    @Test
    void 目录里只有别的文件时返回null() throws IOException {
        String video = video("EP01.mkv");
        touch("EP02.ass");
        touch("EP01 简繁.ass");
        assertNull(SubtitleFinder.find(video), "主名不同的字幕不算「同名」，不能瞎命中");
    }

    @Test
    void 同时存在时按ass优先于srt() throws IOException {
        String video = video("EP01.mkv");
        touch("EP01.srt");
        touch("EP01.ass");
        String found = SubtitleFinder.find(video);
        assertEquals(".ass", found.substring(found.lastIndexOf('.')));
    }

    @Test
    void 主名比对忽略大小写() throws IOException {
        String video = video("EP01.MKV");
        touch("ep01.SRT");
        assertNotNull(SubtitleFinder.find(video), "大小写不同不算不同名");
    }

    @Test
    void 不递归到子目录() throws IOException {
        String video = video("EP01.mkv");
        Files.createDirectories(dir.resolve("Subs"));
        Files.writeString(dir.resolve("Subs").resolve("EP01.ass"), "s");
        assertNull(SubtitleFinder.find(video), "字幕另放进 Subs/ 是已知覆盖不到的情况，必须如实返回 null");
    }

    @Test
    void 带sc中缀的字幕属于已知不精确() throws IOException {
        String video = video("EP01.mkv");
        touch("EP01.sc.ass");
        assertNull(SubtitleFinder.find(video), "已知不精确：漏判的后果是没有字幕，方向明确（规格 4.2）");
    }

    @Test
    void 视频路径为空或目录不存在时不抛异常() {
        assertNull(SubtitleFinder.find(null));
        assertNull(SubtitleFinder.find(""));
        assertNull(SubtitleFinder.find("   "));
        assertNull(SubtitleFinder.find(dir.resolve("没有这个目录").resolve("EP01.mkv").toString()));
    }

    @Test
    void 扩展名优先级顺序被钉死() {
        assertEquals(List.of(".ass", ".srt", ".ssa", ".sub", ".vtt"), SubtitleFinder.EXTENSIONS);
    }
}
