package com.smartanime.ai;

import com.smartanime.dto.AiFilterResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 自然语言 → 筛选条件的规则解析与结果归一化。
 *
 * <p>这个类有两个职责，都刻意做成**不依赖任何 Spring 组件、不发网络请求**的纯函数：</p>
 *
 * <ol>
 *   <li><b>兜底</b>：{@link #fallback} 用关键词规则把一句话拆成筛选条件。当大模型不可用
 *       （没配 Key、超时、返回了非法 JSON）时，接口仍然要给出可用的结果，而不是让
 *       「AI 筛选」这个面板直接报错——用户按下按钮却什么也没发生，比识别得粗糙得多要糟。</li>
 *   <li><b>归一化</b>：{@link #normalize} 把模型给的自由文本收进白名单。模型完全可能返回
 *       "1080P"、"4K"、"简中"、"按体积最大" 这类等价但写法不同的值，也可能凭空编一个字幕组名；
 *       这些值如果原样透传到前端，轻则下拉框选不中，重则筛出 0 条结果。</li>
 * </ol>
 *
 * <p>规则与前端 {@code frontend/src/utils/filterText.ts} 保持一致，两边的兜底结论应当相同，
 * 否则同一句话在「后端挂了」和「后端没挂」两种情况下会得到不同结果，很难排查。</p>
 */
@Component
public class FilterTextParser {

    /** 分辨率：长边像素 → 规范写法。顺序有意义，2160 必须排在 1080 前面 */
    private static final List<Map.Entry<Pattern, String>> RESOLUTION_PATTERNS = List.of(
            pattern("2160|4k|uhd", "2160p"),
            pattern("1440|2k", "1440p"),
            pattern("1080|fhd", "1080p"),
            pattern("720", "720p"));

    /** 语言：越具体的组合越要先匹配，否则「简繁日」会被「简体」规则截胡 */
    private static final List<Map.Entry<Pattern, String>> LANGUAGE_PATTERNS = List.of(
            pattern("简繁日|简日繁", "简繁日"),
            pattern("简繁", "简繁"),
            pattern("简日", "简日"),
            pattern("简体|简中|chs", "简体"),
            pattern("繁体|繁中|cht", "繁体"),
            pattern("日语|生肉|raw", "日语"));

    /** 排序意图：用户说的是「最大 / 最新 / 最快」，要映射到接口认识的 size / date / seeders */
    private static final List<Map.Entry<Pattern, String>> SORT_PATTERNS = List.of(
            pattern("体积|最大|清晰|画质|大文件", "size"),
            pattern("最新|最近|新出|刚出", "date"),
            pattern("做种|种子多|速度|快", "seeders"));

    /** 模型可能返回的等价写法 → 接口白名单取值。key 一律小写 */
    private static final Map<String, String> RESOLUTION_ALIASES = Map.ofEntries(
            Map.entry("2160p", "2160p"), Map.entry("2160", "2160p"),
            Map.entry("4k", "2160p"), Map.entry("uhd", "2160p"),
            Map.entry("1440p", "1440p"), Map.entry("1440", "1440p"), Map.entry("2k", "1440p"),
            Map.entry("1080p", "1080p"), Map.entry("1080", "1080p"),
            Map.entry("fhd", "1080p"), Map.entry("fullhd", "1080p"),
            Map.entry("720p", "720p"), Map.entry("720", "720p"));

    private static final Map<String, String> LANGUAGE_ALIASES = Map.ofEntries(
            Map.entry("简体", "简体"), Map.entry("简中", "简体"), Map.entry("chs", "简体"),
            Map.entry("zh-cn", "简体"), Map.entry("简体中文", "简体"), Map.entry("sc", "简体"),
            Map.entry("繁体", "繁体"), Map.entry("繁中", "繁体"), Map.entry("cht", "繁体"),
            Map.entry("zh-tw", "繁体"), Map.entry("繁体中文", "繁体"), Map.entry("tc", "繁体"),
            Map.entry("简繁", "简繁"), Map.entry("简繁双语", "简繁"),
            Map.entry("简日", "简日"), Map.entry("简繁日", "简繁日"),
            Map.entry("日语", "日语"), Map.entry("生肉", "日语"), Map.entry("raw", "日语"),
            Map.entry("jp", "日语"), Map.entry("ja", "日语"));

    private static final Map<String, String> SORT_ALIASES = Map.ofEntries(
            Map.entry("size", "size"), Map.entry("体积", "size"), Map.entry("最大", "size"),
            Map.entry("文件体积", "size"), Map.entry("大小", "size"),
            Map.entry("date", "date"), Map.entry("时间", "date"), Map.entry("最新", "date"),
            Map.entry("发布时间", "date"), Map.entry("最近", "date"),
            Map.entry("seeders", "seeders"), Map.entry("做种", "seeders"),
            Map.entry("做种数", "seeders"), Map.entry("种子", "seeders"));

    /** 排序值 → 面向用户的说法，只用于生成 explain */
    private static final Map<String, String> SORT_LABELS = Map.of(
            "size", "按体积",
            "date", "按发布时间",
            "seeders", "按做种人数");

    /** 模型常把「字幕组」当成名称的一部分带出来，匹配前先摘掉 */
    private static final Pattern SUBGROUP_SUFFIX = Pattern.compile("(字幕组|字幕社|字幕)$");

    private static Map.Entry<Pattern, String> pattern(String regex, String value) {
        return Map.entry(Pattern.compile(regex, Pattern.CASE_INSENSITIVE), value);
    }

    /**
     * 规则兜底解析。用于模型不可用，或模型返回的结果里一个条件都没识别出来。
     *
     * @param text           用户原话
     * @param knownSubgroups 真实字幕组候选，用于把「喵萌」对齐到「喵萌奶茶屋」
     * @param reason         附加在 explain 前面的原因说明，如「AI 暂不可用」；可为空
     */
    public AiFilterResult fallback(String text, List<String> knownSubgroups, String reason) {
        String source = text == null ? "" : text;

        String resolution = firstMatch(RESOLUTION_PATTERNS, source);
        String language = firstMatch(LANGUAGE_PATTERNS, source);
        String sort = firstMatch(SORT_PATTERNS, source);
        String subgroup = matchSubgroup(extractSubgroupGuess(source, knownSubgroups), knownSubgroups);

        AiFilterResult result = new AiFilterResult();
        result.setResolution(resolution);
        result.setLanguage(language);
        result.setSort(sort);
        result.setSubgroup(subgroup);

        long hit = countNonNull(resolution, language, sort, subgroup);
        String detail = hit > 0
                ? "识别出 " + hit + " 个条件：" + String.join("、", summarize(result))
                : "没能从这句话里识别出明确条件，会直接用关键词搜索";
        result.setExplain(joinReason(reason, detail));
        return result;
    }

    /**
     * 把模型返回的自由文本收进白名单。
     *
     * @param raw            模型返回的原始结果
     * @param originalText   用户原话，用于模型什么都没识别出来时转交兜底解析
     * @param knownSubgroups 真实字幕组候选
     * @param animeKeyword   当前搜索关键词，仅用于回显
     */
    public AiFilterResult normalize(AiFilterResult raw,
                                    String originalText,
                                    List<String> knownSubgroups,
                                    String animeKeyword) {
        String resolution = canonical(raw == null ? null : raw.getResolution(), RESOLUTION_ALIASES);
        String language = canonical(raw == null ? null : raw.getLanguage(), LANGUAGE_ALIASES);
        String sort = canonical(raw == null ? null : raw.getSort(), SORT_ALIASES);
        String subgroup = matchSubgroup(raw == null ? null : raw.getSubgroup(), knownSubgroups);

        // 模型一个字段都没给出时，它多半是没读懂或返回了空 JSON，
        // 这时相对「返回全空」而言，规则解析反而更可能命中用户意图
        if (countNonNull(resolution, language, sort, subgroup) == 0) {
            AiFilterResult ruleBased = fallback(originalText, knownSubgroups, "AI 未给出明确条件，已用规则解析");
            ruleBased.setKeyword(echoKeyword(animeKeyword, originalText));
            return ruleBased;
        }

        AiFilterResult result = new AiFilterResult();
        result.setResolution(resolution);
        result.setLanguage(language);
        result.setSort(sort);
        result.setSubgroup(subgroup);
        result.setKeyword(echoKeyword(animeKeyword, originalText));
        result.setExplain(explain(raw, result, knownSubgroups));
        return result;
    }

    /**
     * 模型给的字幕组名 → 候选列表里的真实名称。
     *
     * <p>匹配分三档，取第一个命中的：完全相等 → 候选名包含猜测 → 猜测包含候选名。
     * 第三档是为了处理用户说的是全称、候选里反而是简称的情况。多义时取最短的那个，
     * 即最通用的一个（「喵萌』同时命中「喵萌奶茶屋」和「喵萌奶茶屋&LoliHouse」时选前者）。</p>
     *
     * <p>对不上就返回 null，即放弃这个条件。这一点是刻意的：资源筛选按字幕组做**精确匹配**，
     * 留一个编造的名字过去只会筛出 0 条，不如不带条件。</p>
     */
    private String matchSubgroup(String guess, List<String> knownSubgroups) {
        String cleaned = clean(guess);
        if (cleaned.isEmpty()) {
            return null;
        }
        String stripped = SUBGROUP_SUFFIX.matcher(cleaned).replaceAll("").trim();
        if (stripped.isEmpty()) {
            stripped = cleaned;
        }
        if (knownSubgroups == null || knownSubgroups.isEmpty()) {
            // 没有候选可比对（关键词还没搜过，或字幕组统计失败了）。
            // 此时无从判断真假，保留用户的意图比直接丢掉更有用，explain 里会说明未经校验。
            return stripped;
        }

        String lower = stripped.toLowerCase(Locale.ROOT);
        for (String candidate : knownSubgroups) {
            if (clean(candidate).equalsIgnoreCase(stripped)) {
                return candidate;
            }
        }
        String best = null;
        for (String candidate : knownSubgroups) {
            if (clean(candidate).toLowerCase(Locale.ROOT).contains(lower)) {
                if (best == null || candidate.length() < best.length()) {
                    best = candidate;
                }
            }
        }
        if (best != null) {
            return best;
        }
        for (String candidate : knownSubgroups) {
            String candidateLower = clean(candidate).toLowerCase(Locale.ROOT);
            if (lower.contains(candidateLower) && (best == null || candidate.length() > best.length())) {
                best = candidate;
            }
        }
        return best;
    }

    /**
     * 从原话里直接找候选字幕组。
     *
     * <p>比让模型猜更可靠：候选名就摆在眼前，包含关系是确定的事实，不需要推断。
     * 用户说「优先喵萌字幕组」而候选里有「喵萌奶茶屋」时，这一步就能直接命中。</p>
     */
    private String extractSubgroupGuess(String text, List<String> knownSubgroups) {
        if (text == null || text.isBlank() || knownSubgroups == null) {
            return null;
        }
        String best = null;
        for (String candidate : knownSubgroups) {
            String name = clean(candidate);
            if (!name.isEmpty() && text.contains(name)
                    && (best == null || name.length() > best.length())) {
                best = candidate;
            }
        }
        if (best != null) {
            return best;
        }
        // 候选名没有整体出现，可能是简称（「喵萌」vs「喵萌奶茶屋」），
        // 退一步用候选名的前缀去原文里找
        for (String candidate : knownSubgroups) {
            String name = clean(candidate);
            for (int len = name.length() - 1; len >= 2; len--) {
                if (text.contains(name.substring(0, len))) {
                    return name.substring(0, len);
                }
            }
        }
        return null;
    }

    private String explain(AiFilterResult raw, AiFilterResult normalized, List<String> knownSubgroups) {
        String fromModel = raw == null ? null : raw.getExplain();
        if (fromModel != null && !fromModel.isBlank()) {
            return fromModel.trim();
        }
        List<String> parts = summarize(normalized);
        StringBuilder builder = new StringBuilder("已识别：").append(String.join("、", parts));
        if (knownSubgroups != null && !knownSubgroups.isEmpty()
                && normalized.getSubgroup() == null
                && raw != null && !clean(raw.getSubgroup()).isEmpty()) {
            builder.append("（提到的字幕组不在当前结果里，已忽略）");
        }
        return builder.toString();
    }

    /** 把结果里的条件说成给人看的一串词，如 [1080p, 简体字幕, 按体积] */
    private List<String> summarize(AiFilterResult result) {
        List<String> parts = new ArrayList<>();
        if (result.getResolution() != null) {
            parts.add(result.getResolution());
        }
        if (result.getLanguage() != null) {
            parts.add(result.getLanguage() + "字幕");
        }
        if (result.getSubgroup() != null) {
            parts.add(result.getSubgroup());
        }
        if (result.getSort() != null) {
            parts.add(SORT_LABELS.getOrDefault(result.getSort(), result.getSort()));
        }
        return parts;
    }

    private String echoKeyword(String animeKeyword, String originalText) {
        String kw = clean(animeKeyword);
        return kw.isEmpty() ? clean(originalText) : kw;
    }

    private String canonical(String value, Map<String, String> aliases) {
        String cleaned = clean(value);
        if (cleaned.isEmpty()) {
            return null;
        }
        String lower = cleaned.toLowerCase(Locale.ROOT);
        String exact = aliases.get(lower);
        if (exact != null) {
            return exact;
        }
        // 模型的写法可能带修饰，如「1080p 高码率」「简体（CHS）」，退化成包含匹配。
        // 取命中的最长别名，保证「简繁日」这类长值优先于「简繁」被选中
        String longestKey = null;
        String matched = null;
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            if (lower.contains(entry.getKey())
                    && (longestKey == null || entry.getKey().length() > longestKey.length())) {
                longestKey = entry.getKey();
                matched = entry.getValue();
            }
        }
        return matched;
    }

    private String firstMatch(List<Map.Entry<Pattern, String>> patterns, String text) {
        for (Map.Entry<Pattern, String> entry : patterns) {
            if (entry.getKey().matcher(text).find()) {
                return entry.getValue();
            }
        }
        return null;
    }

    private String joinReason(String reason, String detail) {
        return reason == null || reason.isBlank() ? detail : reason + "。" + detail;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private long countNonNull(String... values) {
        long count = 0;
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                count++;
            }
        }
        return count;
    }
}
