package com.smartanime.common;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;

/**
 * 外接字幕的发现，对应规格 4.2。
 *
 * <p>规则：视频所在目录下，文件名主干相同（忽略大小写）的字幕文件，扩展名按
 * {@link #EXTENSIONS} 的顺序取第一个命中。<b>不递归</b> —— 把字幕另放进 Subs/ 子目录的覆盖不到，
 * 此时按「无外接字幕」处理，也就是默认浏览器播放。这是一个方向明确的已知不精确：
 * 漏判的后果是浏览器播放时没有字幕，而多判的后果是把能正常浏览器播放的集推进 PotPlayer。</p>
 *
 * <p>为什么是「现算」而不是入库时写进 {@code episode.subtitle_path}：那个字段一旦成为第二份副本
 * 就会变旧（用户在资源管理器里挪一下文件就不同步了），磁盘才是唯一的事实源。</p>
 */
public final class SubtitleFinder {

    /** 按优先级排列：同时存在时取靠前的那个 */
    public static final List<String> EXTENSIONS = List.of(".ass", ".srt", ".ssa", ".sub", ".vtt");

    private SubtitleFinder() {
    }

    public static String find(String videoPath) {
        if (videoPath == null || videoPath.isBlank()) {
            return null;
        }
        Path video = Paths.get(videoPath).toAbsolutePath().normalize();
        Path dir = video.getParent();
        if (dir == null || !Files.isDirectory(dir)) {
            return null;
        }
        String base = stem(video.getFileName().toString()).toLowerCase(Locale.ROOT);

        String best = null;
        int bestRank = Integer.MAX_VALUE;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path candidate : stream) {
                String fileName = candidate.getFileName().toString();
                int dot = fileName.lastIndexOf('.');
                if (dot <= 0) {
                    continue;
                }
                int rank = EXTENSIONS.indexOf(fileName.substring(dot).toLowerCase(Locale.ROOT));
                if (rank < 0 || rank >= bestRank) {
                    continue;
                }
                if (!stem(fileName).toLowerCase(Locale.ROOT).equals(base)) {
                    continue;
                }
                bestRank = rank;
                best = candidate.toString();
            }
        } catch (IOException ex) {
            // 读不了目录就当没有字幕：播放方式的默认值退回浏览器，不影响播放本身
            return null;
        }
        return best;
    }

    /** 去掉最后一个扩展名；以点开头的隐藏文件不算有主干 */
    private static String stem(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
