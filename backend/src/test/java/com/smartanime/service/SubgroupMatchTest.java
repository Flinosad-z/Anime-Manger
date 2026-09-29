package com.smartanime.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ResourceService#subgroupMatches} 的匹配方向测试。
 *
 * <p>这个方法守着「用户说的名字」和「资源里的名字」对不上的那一类问题。用户和 AI 说出口的
 * 常常是简称——「优先喵萌字幕组」而资源里写的是「喵萌奶茶屋」。这里以前是精确相等，
 * 于是筛出 0 条，看起来就像这个字幕组没做这部番，用户没有任何线索看出是匹配方式的问题。</p>
 *
 * <p>这段逻辑原本埋在 {@code filter()} 的流式调用里，只能靠「搜一次看结果」间接验证，
 * 所以顺手提成了静态方法。它不依赖 Spring、不发网络请求，因此能在离线环境下直接断言。</p>
 */
class SubgroupMatchTest {

    @Test
    @DisplayName("筛选词为空 = 不筛，任何字幕组都算命中")
    void blankFilterMatchesEverything() {
        assertThat(ResourceService.subgroupMatches(null, "喵萌奶茶屋")).isTrue();
        assertThat(ResourceService.subgroupMatches("", "喵萌奶茶屋")).isTrue();
        assertThat(ResourceService.subgroupMatches("   ", "喵萌奶茶屋")).isTrue();
    }

    @Test
    @DisplayName("精确命中：忽略大小写与空白")
    void exactMatchIgnoresCaseAndSpaces() {
        assertThat(ResourceService.subgroupMatches("喵萌奶茶屋", "喵萌奶茶屋")).isTrue();
        assertThat(ResourceService.subgroupMatches("LoliHouse", "lolihouse")).isTrue();
        assertThat(ResourceService.subgroupMatches("Loli House", "LoliHouse")).isTrue();
    }

    @Test
    @DisplayName("用户说简称、资源里是全称时命中：喵萌 → 喵萌奶茶屋")
    void matchesWhenFilterIsAnAbbreviation() {
        assertThat(ResourceService.subgroupMatches("喵萌", "喵萌奶茶屋")).isTrue();
        // 联合出品的名字里也含「喵萌」，同样应当命中
        assertThat(ResourceService.subgroupMatches("喵萌", "喵萌奶茶屋&LoliHouse")).isTrue();
        assertThat(ResourceService.subgroupMatches("LoliHouse", "喵萌奶茶屋&LoliHouse")).isTrue();
    }

    @Test
    @DisplayName("用户写全称、资源里反而是简称时也命中")
    void matchesWhenFilterIsTheLongerName() {
        assertThat(ResourceService.subgroupMatches("喵萌奶茶屋", "喵萌")).isTrue();
    }

    @Test
    @DisplayName("无关的字幕组不命中")
    void doesNotMatchUnrelatedNames() {
        assertThat(ResourceService.subgroupMatches("喵萌", "桜都字幕组")).isFalse();
        assertThat(ResourceService.subgroupMatches("幻月", "喵萌奶茶屋")).isFalse();
    }

    @Test
    @DisplayName("单个字不参与包含匹配，否则「喵」会命中所有带喵的名字")
    void singleCharacterNeverMatchesByContainment() {
        assertThat(ResourceService.subgroupMatches("喵", "喵萌奶茶屋")).isFalse();
        assertThat(ResourceService.subgroupMatches("a", "ANi")).isFalse();
        // 但精确相等仍然算命中
        assertThat(ResourceService.subgroupMatches("喵", "喵")).isTrue();
    }

    @Test
    @DisplayName("资源没有字幕组时不命中，避免「筛了字幕组却混进无字幕组的条目」")
    void blankItemSubgroupNeverMatches() {
        assertThat(ResourceService.subgroupMatches("喵萌", null)).isFalse();
        assertThat(ResourceService.subgroupMatches("喵萌", "")).isFalse();
    }
}
