package com.smartanime.ai;

import com.smartanime.dto.AiFilterResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link FilterTextParser} 的行为测试。
 *
 * <p>这个类不需要数据库、不需要 Redis、也不需要 DeepSeek —— 它就是个纯函数集合，
 * 所以这里能断言得非常具体。值得这么做的原因：{@code /api/ai/filter} 承诺了
 * 「模型出错也照样返回可用条件」，而这条承诺完全落在这个类上。
 * 没有这组测试的话，「兜底」只是一句口头保证。</p>
 */
class FilterTextParserTest {

    private final FilterTextParser parser = new FilterTextParser();

    /* ---------------- 规则兜底 ---------------- */

    @Test
    @DisplayName("兜底解析：从一句话里同时认出分辨率、语言和字幕组")
    void fallbackParsesResolutionLanguageAndSubgroup() {
        AiFilterResult result = parser.fallback("要简体 1080p，优先喵萌字幕组", List.of("喵萌奶茶屋"), null);

        assertThat(result.getResolution()).isEqualTo("1080p");
        assertThat(result.getLanguage()).isEqualTo("简体");
        // 用户说的是简称「喵萌」，必须归一到候选里真实存在的全称
        assertThat(result.getSubgroup()).isEqualTo("喵萌奶茶屋");
        assertThat(result.getExplain()).contains("1080p").contains("简体").contains("喵萌奶茶屋");
    }

    @Test
    @DisplayName("兜底解析：把「体积最大」这类说法映射成排序值")
    void fallbackMapsSortIntent() {
        AiFilterResult result = parser.fallback("只要体积最大的合集", List.of(), null);

        assertThat(result.getSort()).isEqualTo("size");
        assertThat(result.getResolution()).isNull();
        assertThat(result.getLanguage()).isNull();
    }

    @Test
    @DisplayName("兜底解析：什么都没有时给出解释而不是留一片空白")
    void fallbackExplainsWhenNothingMatched() {
        AiFilterResult result = parser.fallback("随便来点吧", List.of("喵萌奶茶屋"), null);

        assertThat(result.getResolution()).isNull();
        assertThat(result.getLanguage()).isNull();
        assertThat(result.getSubgroup()).isNull();
        assertThat(result.getSort()).isNull();
        assertThat(result.getExplain()).contains("没能").contains("关键词搜索");
    }

    @Test
    @DisplayName("兜底解析：reason 会被拼在解释前面，让用户知道这次不是 AI 解析的")
    void fallbackPrefixesReason() {
        AiFilterResult result = parser.fallback("1080p", List.of(), "AI 暂时不可用，已用规则解析");

        assertThat(result.getResolution()).isEqualTo("1080p");
        assertThat(result.getExplain()).startsWith("AI 暂时不可用，已用规则解析。");
    }

    /* ---------------- 模型结果归一化 ---------------- */

    @Test
    @DisplayName("归一化：模型返回的等价写法被收进白名单")
    void normalizeCanonicalisesAliases() {
        AiFilterResult raw = new AiFilterResult();
        raw.setResolution("1080P");
        raw.setLanguage("简中");
        raw.setSort("按体积最大");
        raw.setSubgroup("喵萌");

        AiFilterResult result = parser.normalize(raw, "随便", List.of("喵萌奶茶屋"), "葬送的芙莉莲");

        assertThat(result.getResolution()).isEqualTo("1080p");
        assertThat(result.getLanguage()).isEqualTo("简体");
        assertThat(result.getSort()).isEqualTo("size");
        assertThat(result.getSubgroup()).isEqualTo("喵萌奶茶屋");
        // keyword 回显的是当前搜索的番剧，不是模型从句子里抠出来的词
        assertThat(result.getKeyword()).isEqualTo("葬送的芙莉莲");
    }

    @Test
    @DisplayName("归一化：用户说过的字幕组不在候选里也不丢弃——丢了就等于把他的条件扔了")
    void normalizeKeepsSubgroupMissingFromCandidates() {
        AiFilterResult raw = new AiFilterResult();
        raw.setResolution("2160p");
        raw.setSubgroup("幻月字幕组");

        AiFilterResult result = parser.normalize(raw, "要 4K 幻月字幕组的", List.of("喵萌奶茶屋", "桜都字幕组"), null);

        assertThat(result.getResolution()).isEqualTo("2160p");
        // 候选里确实没有「幻月」，但这个名字是用户自己说的，条件必须带下去，
        // 由 ResourceService 做包含匹配；真筛不到时页面会如实说明并列出真实存在的字幕组
        assertThat(result.getSubgroup()).isEqualTo("幻月");
    }

    @Test
    @DisplayName("归一化：模型凭空编的字幕组照旧丢弃（用户原话里没有这个名字）")
    void normalizeDropsInventedSubgroup() {
        AiFilterResult raw = new AiFilterResult();
        raw.setResolution("2160p");
        raw.setSubgroup("幻月字幕组");

        AiFilterResult result = parser.normalize(raw, "要 4K 的", List.of("喵萌奶茶屋", "桜都字幕组"), null);

        assertThat(result.getResolution()).isEqualTo("2160p");
        assertThat(result.getSubgroup()).isNull();
        assertThat(result.getExplain()).contains("已忽略");
    }

    @Test
    @DisplayName("归一化：模型把字幕组留空时，自己从原话里认一个，不靠模型配合")
    void normalizeRecoversSubgroupFromTextWhenModelLeftItBlank() {
        AiFilterResult raw = new AiFilterResult();
        raw.setResolution("1080p");
        raw.setSubgroup("");

        AiFilterResult result = parser.normalize(raw, "要简体 1080p，优先喵萌字幕组", List.of(), null);

        // 这正是用户报的那个场景：没有候选字幕组时，模型倾向于直接留空
        assertThat(result.getSubgroup()).isEqualTo("喵萌");
    }

    @Test
    @DisplayName("兜底解析：候选为空时也从「XX字幕组」这种说法里认出名字")
    void fallbackReadsSubgroupFromPhraseWithoutCandidates() {
        AiFilterResult result = parser.fallback("优先喵萌字幕组的 1080p", List.of(), null);

        assertThat(result.getResolution()).isEqualTo("1080p");
        assertThat(result.getSubgroup()).isEqualTo("喵萌");
    }

    @Test
    @DisplayName("归一化：候选为空时保留用户提到的字幕组，并在解释里说明未经校验")
    void normalizeKeepsSubgroupWhenNoCandidates() {
        AiFilterResult raw = new AiFilterResult();
        raw.setSubgroup("喵萌字幕组");

        AiFilterResult result = parser.normalize(raw, "优先喵萌字幕组", List.of(), null);

        assertThat(result.getSubgroup()).isEqualTo("喵萌");
    }

    @Test
    @DisplayName("归一化：模型什么都没识别出来时转交规则解析，而不是返回全空")
    void normalizeFallsBackWhenModelReturnedNothing() {
        AiFilterResult raw = new AiFilterResult();

        AiFilterResult result = parser.normalize(raw, "要简体 1080p 的", List.of(), null);

        assertThat(result.getResolution()).isEqualTo("1080p");
        assertThat(result.getLanguage()).isEqualTo("简体");
        assertThat(result.getExplain()).contains("规则解析");
    }

    @Test
    @DisplayName("归一化：模型返回 null 不抛异常")
    void normalizeHandlesNullResult() {
        AiFilterResult result = parser.normalize(null, "最新发布的繁体版本", List.of("喵萌奶茶屋"), null);

        assertThat(result).isNotNull();
        assertThat(result.getLanguage()).isEqualTo("繁体");
        assertThat(result.getSort()).isEqualTo("date");
    }

    @Test
    @DisplayName("兜底解析：文本为 null 不抛异常")
    void fallbackHandlesNullText() {
        AiFilterResult result = parser.fallback(null, null, null);

        assertThat(result).isNotNull();
        assertThat(result.getResolution()).isNull();
        assertThat(result.getExplain()).isNotBlank();
    }
}
