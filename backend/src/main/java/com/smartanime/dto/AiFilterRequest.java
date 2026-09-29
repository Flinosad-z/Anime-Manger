package com.smartanime.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * AI 筛选解析请求体，对应 POST /api/ai/filter。
 *
 * <p>与 {@code /api/ai/chat} 的区别：对话是有状态的、多轮的；而这里是一次性的
 * 「一句话 → 结构化筛选条件」转换，不写会话记忆，也不需要工具调用。</p>
 */
@Data
public class AiFilterRequest implements Serializable {

    /** 用户的自然语言描述，如「要简体 1080p，优先喵萌字幕组」 */
    @NotBlank(message = "不能为空")
    private String keyword;

    /**
     * 当前搜索的番剧关键词（可选）。
     *
     * <p>只作为上下文告诉模型「用户正在找哪部番」，不参与结果字段的计算；
     * 为空时模型仅根据 {@link #keyword} 判断。</p>
     */
    private String animeKeyword;

    /**
     * 当前关键词下真实存在的字幕组名称（可选）。
     *
     * <p>为什么要把这个列表传给后端：mikan 上的字幕组名是「喵萌奶茶屋」这类完整名称，
     * 而用户嘴上说的是「喵萌」。如果放任模型自由生成字幕组名，结果会落到资源筛选的
     * 精确匹配上，直接筛出 0 条。有了这份候选列表，后端就能把模型的猜测**归一到真实名称**，
     * 对不上就丢弃该字段而不是给出一个必然查不到的条件。</p>
     */
    private List<String> subgroups;
}
