package com.smartanime.service;

import com.smartanime.config.AppProperties;
import com.smartanime.dto.SystemConfigDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配置回显「值真的取出来了没有」的守卫。
 *
 * <p>{@link com.smartanime.dto.SystemConfigDTOTest} 只序列化 DTO 本身，管的是响应<b>形状</b>
 * （分组、kebab-case 键名）；它管不了 {@link SystemService#config()} 里那一行
 * {@code mikan.setProxy(...)} 有没有写。少写那一行，DTO 里字段还在、键名也对，
 * 接口照样 200，只是设置页上那一格永远空白 —— 编译、测试、类型检查全绿。</p>
 *
 * <p>为什么这一格特别值得守：2026-10-04 后端连不上 mikan 而浏览器正常，根因是
 * <b>Java 不使用 Windows 系统代理</b>，唯一的修法是用户自己往 {@code app.mikan.proxy}
 * 里填地址。也就是说「配了没配、填得对不对」正是最需要被看到的时候 ——
 * 偏偏这一格看不见的话，用户只能去翻那个最容易搞错的配置文件。</p>
 */
class SystemConfigEchoTest {

    /** config() 只用到 properties 与 environment，其余依赖传 null 即可 */
    private SystemService serviceWith(AppProperties properties) {
        return new SystemService(
                null, null, null, null, null, null,
                properties, new MockEnvironment());
    }

    private AppProperties propertiesWithProxy(String proxy) {
        AppProperties properties = new AppProperties();
        properties.getMikan().setProxy(proxy);
        properties.getBangumi().setProxy("");
        properties.getAi().setTimeout(Duration.ofSeconds(30));
        return properties;
    }

    @Test
    @DisplayName("app.mikan.proxy 真的被填进了回显，而不是留着一格空白")
    void mikanProxyIsActuallyReadFromProperties() {
        SystemConfigDTO dto = serviceWith(propertiesWithProxy("http://127.0.0.1:7890")).config();

        assertThat(dto.getMikan().getProxy())
                .as("设置页要靠这一格确认代理配上了；为空说明 SystemService 里漏了 setProxy")
                .isEqualTo("http://127.0.0.1:7890");
    }

    @Test
    @DisplayName("没配代理时如实回显空串，不能编一个默认值出来")
    void missingProxyIsReportedAsEmpty() {
        SystemConfigDTO dto = serviceWith(propertiesWithProxy("")).config();

        // 回显必须是「配置里到底是什么」，不是「程序认为它应该是什么」：
        // 这里显示 7890 会让用户以为代理已经生效，而他根本没配过
        assertThat(dto.getMikan().getProxy()).isEmpty();
    }
}
