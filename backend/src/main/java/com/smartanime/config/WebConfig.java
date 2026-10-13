package com.smartanime.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置：放行 Vue 开发服务器（5173）的跨域请求。
 *
 * <p>只是本地个人工具，没有 Spring Security，也就不存在 credentials 与通配符 Origin 的冲突，
 * 直接放行 localhost 的常见端口最简单；生产构建后前端与后端同源，这段配置不生效也无副作用。</p>
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                // 前端虽然由 <video> 直接取流、不走 XHR，但跨域时这几个头默认读不到，
                // 调试时想看一眼 Content-Range 会被挡掉，白白浪费一轮排查。
                .exposedHeaders("Content-Range", "Accept-Ranges", "Content-Length")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
