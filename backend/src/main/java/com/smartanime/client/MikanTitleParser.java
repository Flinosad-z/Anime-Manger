package com.smartanime.client;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * mikan 资源标题解析器。
 *
 * <p>规格文档 5.1 明确了两种标题形态，本类只负责把标题字符串拆成结构化字段，
 * 不涉及任何网络访问，方便单独验证。</p>
 *
 * <p>设计上刻意区分「带方括号的标准形态」与「自由文本形态」两条路径：
 * RSS 里的标题几乎都是标准的 {@code 【组】...[名][集][语言][分辨率][格式]}，
 * 而搜索页/第三方来源会出现 {@code [组] 名称 | 01-28 [简繁字幕] BDrip 1080p x265} 这种写法。
 * 前者可以用「先定位集数 token、再左右切分」的确定性算法，后者只能靠关键词正则兜底。</p>
 */
@Slf4j
public final class MikanTitleParser {

    /** 字幕组：标题开头的 【...】 */
    private static final Pattern SUBGROUP_BRACKET = Pattern.compile("^【([^】]+)】");

    /** 自由形态下用来兜底识别字幕组的开头 [xxx] */
    private static final Pattern SUBGROUP_LEADING = Pattern.compile("^\\[([^\\]]+)\\]");

    /** 方括号 token */
    private static final Pattern BRACKET = Pattern.compile("\\[([^\\]]*)]");

    /** 单集：[14] 或 [12.5] */
    private static final Pattern EP_SINGLE = Pattern.compile("^(\\d{1,3}(?:\\.\\d)?)$");

    /** 合集：[01-13] / [01~13] / [01-13+SP] */
    private static final Pattern EP_RANGE = Pattern.compile("^(\\d{1,3})\\s*[-~]\\s*(\\d{1,3})(?:\\+.*)?$");

    /** 语言标记，长词在前避免「简繁」被「简体」的短匹配截断 */
    private static final Pattern LANG = Pattern.compile(
            "简繁日|繁简日|简繁|繁简|简体|繁体|简日|繁日|日简|日中|中日|日语|简中|繁中|中字|双语|内嵌|外挂|生肉");

    /** 分辨率 */
    private static final Pattern RESOLUTION = Pattern.compile(
            "(?i)(4320p|2160p|1440p|1080p|720p|576p|480p|360p|8K|4K)");

    /** 格式 / 压制特征，长的写在前面，否则 WEB-DL 会被 WEB 抢先匹配 */
    private static final Pattern FORMAT = Pattern.compile(
            "(?i)(BDRemux|BDrip|BDRip|BluRay|WEB-DL|WEBrip|WEBRip|TVRip|HDTV|DVDRip|"
                    + "HEVC|x265|x264|H\\.265|H\\.264|AVC|AV1|Ma10p|10bit|FLAC|OPUS|AAC|"
                    + "MP4|MKV|RMVB|AVI|MOV|WEBM)");

    /** 全串兜底用的集数区间，例如 "| 01-28+SPx11" */
    private static final Pattern FREE_RANGE = Pattern.compile("(\\d{1,3})\\s*[-~]\\s*(\\d{1,3})");

    /** 全串兜底用的「第 N 话」 */
    private static final Pattern FREE_SINGLE = Pattern.compile("第\\s*(\\d{1,3}(?:\\.\\d)?)\\s*[话話集]");

    /** 体积文本，例如描述里的 "[528.39 MB]" */
    private static final Pattern SIZE_TEXT = Pattern.compile(
            "(?i)([\\d.]+)\\s*(TB|GB|MB|KB|B)\\b");

    private MikanTitleParser() {
    }

    /**
     * 解析标题。
     *
     * @param rawTitle 原始标题
     * @return 解析结果，任何字段都可能为 null（解析不出就不猜）
     */
    public static ParsedTitle parse(String rawTitle) {
        ParsedTitle result = new ParsedTitle();
        if (rawTitle == null || rawTitle.isBlank()) {
            return result;
        }
        String title = rawTitle.trim();

        // 1. 收集方括号 token，并定位「集数 token」——它是名字与元数据的分界线
        List<String> tokens = new ArrayList<>();
        Matcher bracketMatcher = BRACKET.matcher(title);
        while (bracketMatcher.find()) {
            tokens.add(bracketMatcher.group(1).trim());
        }
        int episodeIdx = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (matchEpisode(tokens.get(i), result)) {
                episodeIdx = i;
                break;
            }
        }

        // 2. 字幕组：优先规范形态的 【...】，否则用开头的 [xxx] 兜底
        //    注意顺序——只要开头是【】，就必须用【】的结果，不能再被 [xxx] 覆盖
        Matcher sg = SUBGROUP_BRACKET.matcher(title);
        boolean canonical = sg.find();
        if (canonical) {
            result.setSubgroup(sg.group(1).trim());
        } else {
            Matcher leading = SUBGROUP_LEADING.matcher(title);
            if (leading.find()) {
                result.setSubgroup(leading.group(1).trim());
            }
        }

        // 3. 作品名：分三种情况取。
        //    规范形态下名字就是集数 token 的前一项；
        //    仍然找不到集数 token 时（例如 [第12话] 这种写法），退而在方括号里找一个「不像元数据」的 token；
        //    再找不到，才去整串的自由文本里截。
        //    方括号兜底只在「以【组名】开头」的规范形态下启用：自由形态的标题里方括号什么都能装
        //    （CRC32 校验码、info hash、乱七八糟的标记），在那里猜方括号比截自由文本更容易猜错。
        if (episodeIdx > 0) {
            splitNames(tokens.get(episodeIdx - 1), result);
        } else {
            String nameToken = canonical ? findNameToken(tokens, result.getSubgroup()) : null;
            if (nameToken != null) {
                splitNames(nameToken, result);
            } else if (episodeIdx < 0) {
                splitNames(extractFreeFormName(title), result);
            }
        }

        // 4. 集数 token 之后的方括号里逐项分类语言 / 分辨率；没归类的当格式候选
        List<String> formatCandidates = new ArrayList<>();
        for (int i = episodeIdx + 1; i < tokens.size(); i++) {
            classify(tokens.get(i), result, formatCandidates);
        }
        // 标准形态没找到集数 token 时，改为全串扫描，保证语言/分辨率/格式/集数仍能被识别
        if (episodeIdx < 0) {
            classifyWholeString(title, result, formatCandidates);
        }
        if (result.getFormat() == null) {
            // 兜底候选必须自身就是一个格式词，否则会把「某番」这类名字 token 当成 MP4 写进库
            for (int i = formatCandidates.size() - 1; i >= 0; i--) {
                Matcher candidate = FORMAT.matcher(formatCandidates.get(i).trim());
                if (candidate.matches()) {
                    result.setFormat(candidate.group());
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 在方括号 token 里找一个像「作品名」的项。
     *
     * <p>判据是「不像任何一类元数据」而不是「像名字」：名字的形态太自由（中文、日文、罗马字、
     * 带符号的简称），反过来排除掉语言/分辨率/格式/纯数字这些已知的元数据形态要可靠得多。</p>
     */
    private static String findNameToken(List<String> tokens, String subgroup) {
        for (String token : tokens) {
            String value = token.trim();
            if (value.isEmpty() || value.equals(subgroup)) {
                continue;
            }
            if (EP_SINGLE.matcher(value).matches() || EP_RANGE.matcher(value).matches()) {
                continue;
            }
            if (LANG.matcher(value).find() || RESOLUTION.matcher(value).find()) {
                continue;
            }
            if (FORMAT.matcher(value).matches()) {
                continue;
            }
            return value;
        }
        return null;
    }

    /** 尝试把 token 识别为集数；识别成功就写入结果并返回 true */
    private static boolean matchEpisode(String token, ParsedTitle result) {
        Matcher range = EP_RANGE.matcher(token);
        if (range.matches()) {
            result.setEpisodeRange(String.format("%s-%s", range.group(1), range.group(2)));
            return true;
        }
        Matcher single = EP_SINGLE.matcher(token);
        if (single.matches()) {
            result.setEpisodeNo(new BigDecimal(single.group(1)));
            return true;
        }
        return false;
    }

    /** 把 "中文名 / 日文名" 拆成两个字段 */
    private static void splitNames(String raw, ParsedTitle result) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        String name = raw.trim();
        // mikan 的规范写法是「中文名 / 日文名」（斜杠两侧带空格），优先按这种切
        String[] parts = name.split("\\s+[/／]\\s+", 2);
        if (parts.length == 2) {
            result.setTitleCn(parts[0].trim());
            result.setTitleJp(parts[1].trim());
            return;
        }
        // 自由形态的标题经常写成「中文名/日文名」不带空格，这时不能盲目按斜杠切：
        // "Fate/stay night" 会被切坏。只有当两侧文字「不是一个语种」时才认定它是中/日名分隔，
        // 即一边含中日文字符、另一边是纯拉丁字母。
        String[] tight = name.split("[/／]", 2);
        if (tight.length == 2 && hasCjk(tight[0]) != hasCjk(tight[1])) {
            result.setTitleCn(tight[0].trim());
            result.setTitleJp(tight[1].trim());
            return;
        }
        result.setTitleCn(name);
    }

    /** 判断是否含有中日文字符（用于区分中文名与拉丁/日文罗马字） */
    private static boolean hasCjk(String text) {
        return text.codePoints().anyMatch(cp ->
                (cp >= 0x4E00 && cp <= 0x9FFF)     // CJK 统一表意
                        || (cp >= 0x3040 && cp <= 0x30FF)  // 平假名 / 片假名
                        || (cp >= 0x3400 && cp <= 0x4DBF)); // CJK 扩展 A
    }

    /** 自由形态下取作品名：跳过开头的 [字幕组]，截到第一个 | 或 [ 为止 */
    private static String extractFreeFormName(String title) {
        String rest = title;
        Matcher leading = SUBGROUP_LEADING.matcher(rest);
        if (leading.find()) {
            rest = rest.substring(leading.end()).trim();
        }
        int cut = rest.length();
        int pipe = rest.indexOf('|');
        int bracket = rest.indexOf('[');
        if (pipe >= 0) {
            cut = Math.min(cut, pipe);
        }
        if (bracket >= 0) {
            cut = Math.min(cut, bracket);
        }
        return rest.substring(0, cut).trim();
    }

    /** 对方括号 token 做语言 / 分辨率 / 格式分类 */
    private static void classify(String token, ParsedTitle result, List<String> formatCandidates) {
        if (token == null || token.isBlank()) {
            return;
        }
        if (result.getLanguage() == null) {
            Matcher lang = LANG.matcher(token);
            if (lang.find()) {
                result.setLanguage(lang.group());
                return;
            }
        }
        if (result.getResolution() == null) {
            Matcher res = RESOLUTION.matcher(token);
            if (res.find()) {
                result.setResolution(res.group().toLowerCase(Locale.ROOT));
                return;
            }
        }
        formatCandidates.add(token);
    }

    /** 自由形态：在整串上扫描语言 / 分辨率 / 格式 / 集数 */
    private static void classifyWholeString(String title, ParsedTitle result, List<String> formatCandidates) {
        if (result.getLanguage() == null) {
            Matcher lang = LANG.matcher(title);
            if (lang.find()) {
                result.setLanguage(lang.group());
            }
        }
        if (result.getResolution() == null) {
            Matcher res = RESOLUTION.matcher(title);
            if (res.find()) {
                result.setResolution(res.group().toLowerCase(Locale.ROOT));
            }
        }
        // 集数必须在格式之前抽：形如 "BDrip 1080p x265" 的标题里格式极容易命中，
        // 一旦先处理格式就 return，集数区间就永远拿不到了
        if (result.getEpisodeNo() == null && result.getEpisodeRange() == null) {
            Matcher range = FREE_RANGE.matcher(title);
            if (range.find()) {
                result.setEpisodeRange(String.format("%s-%s", range.group(1), range.group(2)));
            } else {
                Matcher single = FREE_SINGLE.matcher(title);
                if (single.find()) {
                    result.setEpisodeNo(new BigDecimal(single.group(1)));
                }
            }
        }
        Matcher format = FORMAT.matcher(title);
        if (format.find()) {
            result.setFormat(format.group());
            return;
        }
        if (!formatCandidates.isEmpty()) {
            result.setFormat(formatCandidates.get(formatCandidates.size() - 1));
        }
    }

    /**
     * 把 "528.39 MB" 这类文本换算成字节数。
     *
     * <p>按 1024 进制换算：mikan 页面展示的体积本身就是按 1024 计算的，
     * 用 1000 会让换算结果与页面显示对不上，用户一眼就能看出差异。</p>
     */
    public static Long parseSizeText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = SIZE_TEXT.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        try {
            double value = Double.parseDouble(matcher.group(1));
            long unit = switch (matcher.group(2).toUpperCase(Locale.ROOT)) {
                case "TB" -> 1024L * 1024 * 1024 * 1024;
                case "GB" -> 1024L * 1024 * 1024;
                case "MB" -> 1024L * 1024;
                case "KB" -> 1024L;
                default -> 1L;
            };
            return (long) (value * unit);
        } catch (NumberFormatException e) {
            log.debug("体积文本解析失败：{}", text);
            return null;
        }
    }

    /** 字节数转人类可读文本，如 48.5 GB */
    public static String formatSize(Long bytes) {
        if (bytes == null || bytes <= 0) {
            return null;
        }
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        double value = bytes;
        int unitIdx = 0;
        while (value >= 1024 && unitIdx < units.length - 1) {
            value /= 1024;
            unitIdx++;
        }
        // 字节级别不显示小数，避免出现 "1.0 B" 这种别扭的展示
        return unitIdx == 0
                ? String.format("%d %s", bytes, units[0])
                : String.format("%.1f %s", value, units[unitIdx]);
    }

    /**
     * 标题解析结果。
     *
     * <p>用独立 POJO 而不是塞进 MikanRssItem，是为了让解析逻辑可以被资源搜索、
     * RSS 订阅、AI 工具三处复用，而不强迫调用方构造完整的 RSS item。</p>
     */
    @Data
    public static class ParsedTitle {
        private String subgroup;
        private String titleCn;
        private String titleJp;
        private BigDecimal episodeNo;
        private String episodeRange;
        private String language;
        private String resolution;
        private String format;
    }
}
