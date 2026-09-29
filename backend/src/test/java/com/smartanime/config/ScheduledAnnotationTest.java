package com.smartanime.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 扫描全部 {@code @Scheduled} 方法，按 Spring 自己的规则校验注解组合是否合法。
 *
 * <p><b>为什么需要这个测试：</b>普通的单元测试只 new 出单个类，不加载 Spring 上下文，
 * 因此 {@code @Scheduled} 写得对不对根本测不到。而不合法的组合不是「运行时悄悄失效」，
 * 是 {@code ScheduledAnnotationBeanPostProcessor} 在<b>启动期</b>直接抛异常，
 * 整个应用起不来 —— 也就是说写了错的注解，构建、测试、静态检查全是绿的，
 * 直到有人真正把服务跑起来才发现。项目交付时确实踩过一次：
 * {@code @Scheduled(cron = ..., initialDelay = 120_000)} 让后端完全无法启动。</p>
 *
 * <p>所以这里不复刻 Spring 的调度行为，只做一件更便宜也更要紧的事：
 * 把 Spring 构造 {@code ScheduledTask} 时的前置校验条件，提到构建阶段来检查。
 * 校验逻辑写在这里是唯一的事实来源，将来新增定时任务会被自动覆盖，不需要记得来改。</p>
 */
class ScheduledAnnotationTest {

    /** 注解法约束的扫描根包，新增模块只要还在 com.smartanime 下就会自动纳入 */
    private static final String BASE_PACKAGE = "com.smartanime";

    @Test
    void allScheduledAnnotationsFollowSpringRules() throws Exception {
        List<String> violations = new ArrayList<>();
        int scanned = 0;

        for (Class<?> type : scanClasses()) {
            for (Method method : type.getDeclaredMethods()) {
                Scheduled scheduled = AnnotationUtils.findAnnotation(method, Scheduled.class);
                if (scheduled == null) {
                    continue;
                }
                scanned++;
                String where = type.getSimpleName() + "#" + method.getName();
                violations.addAll(validate(where, scheduled));
            }
        }

        // 防止这个测试变成「空扫一遍恒过」：库里明明有定时任务，却因为扫描逻辑坏掉而一个都没找到
        assertThat(scanned)
                .as("没有扫描到任何 @Scheduled 方法，说明扫描逻辑本身失效了，这个测试等于没跑")
                .isGreaterThan(0);

        assertThat(violations)
                .as("存在 Spring 在启动期会直接拒绝的 @Scheduled 组合，应用将无法启动")
                .isEmpty();
    }

    /**
     * 校验单个 {@code @Scheduled}，条件与 Spring
     * {@code ScheduledAnnotationBeanPostProcessor#processScheduledTask} 的判定保持一致。
     *
     * <p>注意 Spring 6.2 把 {@code cron()} 的返回类型从 {@code String[]} 改成了 {@code String}
     * （本项目用的就是 6.2.6），所以这里按单值处理。</p>
     */
    private List<String> validate(String where, Scheduled scheduled) {
        List<String> problems = new ArrayList<>();

        String cron = scheduled.cron() == null ? "" : scheduled.cron().trim();
        // Spring 的约定：cron = "-" 表示显式停用这个任务，此时不需要任何触发条件
        boolean explicitlyDisabled = Scheduled.CRON_DISABLED.equals(cron);
        boolean hasCron = !cron.isEmpty() && !explicitlyDisabled;
        boolean hasFixedDelay = scheduled.fixedDelay() >= 0 || !scheduled.fixedDelayString().isBlank();
        boolean hasFixedRate = scheduled.fixedRate() >= 0 || !scheduled.fixedRateString().isBlank();
        boolean hasFixedDelayOrRate = hasFixedDelay || hasFixedRate;
        // cron / fixedDelay / fixedRate 三者至少要有一个，否则定时任务没有触发条件
        boolean hasTrigger = hasCron || hasFixedDelayOrRate || explicitlyDisabled;
        boolean hasInitialDelay = scheduled.initialDelay() >= 0 || !scheduled.initialDelayString().isBlank();

        if (hasCron && hasFixedDelayOrRate) {
            problems.add(where + "：cron 与 fixedDelay/fixedRate 不能同时使用（Spring: "
                    + "'fixedDelay'/'fixedRate' not supported for cron triggers）");
        }
        if (hasFixedDelay && hasFixedRate) {
            problems.add(where + "：fixedDelay 与 fixedRate 不能同时使用，只能选一个");
        }
        if (hasCron && hasInitialDelay) {
            // 踩过的那一条。cron 本身就是「到点才跑」，首次执行天然不在启动瞬间，本来也不需要 initialDelay
            problems.add(where + "：cron 触发器不支持 initialDelay（Spring: "
                    + "'initialDelay' not supported for cron triggers），整个应用会启动失败。"
                    + "需要延迟首次执行请改用 fixedDelay + initialDelay");
        }
        if (!hasTrigger) {
            problems.add(where + "：没有指定任何触发方式，必须给出 cron、fixedDelay 或 fixedRate 之一");
        }
        return problems;
    }

    /**
     * 扫描 classpath 上的全部类，含测试类。
     *
     * <p>用「全部匹配」的过滤器而不是 {@code AssignableTypeFilter(Object.class)}：
     * 后者依赖类型可解析，扫到某些可选依赖缺失的类时行为不好预期；
     * 而这里只需要把候选类交出来，逐个反射看方法，越简单越不容易坏。</p>
     */
    private List<Class<?>> scanClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter((metadataReader, factory) -> true);

        ClassLoader classLoader = getClass().getClassLoader();
        List<Class<?>> classes = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            String className = definition.getBeanClassName();
            if (className == null || className.endsWith("package-info") || className.contains("module-info")) {
                continue;
            }
            // initialize=false：只读方法上的注解，不触发类的静态初始化，避免连带加载外部依赖
            classes.add(Class.forName(className, false, classLoader));
        }
        return classes;
    }
}
