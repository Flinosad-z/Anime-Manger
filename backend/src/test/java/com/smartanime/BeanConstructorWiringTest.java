package com.smartanime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 扫描全部 Spring bean 类，校验 Spring 真的能把它们构造出来。
 *
 * <p><b>为什么需要这个测试：</b>2026-10-04 后端启动直接失败——
 * {@code Failed to instantiate [com.smartanime.client.MikanClient]: No default constructor found}。
 * 起因是给 {@code MikanClient} 加了一个「供测试注入假 HttpClient」的构造函数：
 * 类上因此有了两个构造函数，而没有一个标 {@code @Autowired}。
 * Spring 的规则是「构造函数上有 {@code @Autowired} 就用它；否则<b>只有唯一一个构造函数</b>时才隐式用它；
 * 再不然就退回找无参构造函数」，于是它去找无参构造函数，找不到，整个应用起不来。</p>
 *
 * <p>这类故障和 {@code ScheduledAnnotationTest} 守的那条是同一类：
 * <b>编译通过、单元测试全绿、静态检查干净，但服务根本启动不了</b>。
 * 普通单元测试只 new 单个类，不加载 Spring 上下文，看不到构造函数的选择；
 * 本项目又依赖 MySQL 与 Redis，完整的 {@code @SpringBootTest} 在没有中间件的机器上跑不起来。
 * 所以这里不复刻整个上下文，只把 Spring 选择构造函数时的前置条件提到构建期来检查——
 * 便宜、确定、且将来新加的 bean 会自动被覆盖，不需要记得来改这里。</p>
 *
 * <p>判定条件刻意与 Spring {@code AutowiredAnnotationBeanPostProcessor#determineCandidateConstructors}
 * 保持一致：只报「Spring 一定会拒绝」的情况，不报「能起来但可能不理想」的情况，
 * 以免守卫本身开始误报，最后被人关掉。</p>
 */
class BeanConstructorWiringTest {

    /** 扫描根包，新增模块只要还在 com.smartanime 下就会自动纳入 */
    private static final String BASE_PACKAGE = "com.smartanime";

    @Test
    @DisplayName("每个 Spring bean 都有 Spring 认得出来的构造函数")
    void everyBeanHasAConstructorSpringCanPick() {
        List<Class<?>> beans = scanBeans();
        List<String> violations = new ArrayList<>();

        for (Class<?> type : beans) {
            String problem = unresolvedConstructor(type);
            if (problem != null) {
                violations.add(problem);
            }
        }

        // 防止这个测试变成「空扫一遍恒过」——库里明明有 bean，却因为扫描逻辑坏掉一个都没找到。
        // 这里不只断言「非空」：只扫到一两个类同样说明扫描坏了，而那种情况下几乎必然恒过
        assertThat(beans.size())
                .as("只扫描到 " + beans.size() + " 个 Spring bean，远少于项目实际数量，"
                        + "说明扫描逻辑失效了，这个测试等于没跑")
                .isGreaterThan(20);

        assertThat(violations)
                .as("这些类 Spring 在启动期无法实例化，应用将无法启动。"
                        + "修法：把 Spring 该用的那个构造函数标上 @Autowired（给测试用的额外构造函数不用标）")
                .isEmpty();
    }

    /**
     * 返回这个类在启动期会让 Spring 挑不出构造函数的原因；不会出问题就返回 {@code null}。
     *
     * <p>跳过不会作为普通 bean 被实例化的类：接口、抽象类、注解、非静态内部类。</p>
     */
    private String unresolvedConstructor(Class<?> type) {
        if (type.isInterface() || type.isAnnotation() || Modifier.isAbstract(type.getModifiers())) {
            return null;
        }
        if (type.isMemberClass() && !Modifier.isStatic(type.getModifiers())) {
            return null;
        }

        Constructor<?>[] constructors = type.getDeclaredConstructors();

        // 只有一个构造函数：Spring 会直接用它，无需标注
        if (constructors.length <= 1) {
            return null;
        }

        for (Constructor<?> constructor : constructors) {
            // 用 AnnotatedElementUtils 而不是 isAnnotationPresent，与 Spring 一致地支持组合注解
            if (AnnotatedElementUtils.hasAnnotation(constructor, Autowired.class)) {
                return null;
            }
        }

        // 有显式的无参构造函数时 Spring 会退回用它（不会抛异常），因此不算启动失败
        for (Constructor<?> constructor : constructors) {
            if (constructor.getParameterCount() == 0) {
                return null;
            }
        }

        StringBuilder names = new StringBuilder();
        for (Constructor<?> constructor : constructors) {
            names.append(names.length() == 0 ? "" : "、")
                    .append(type.getSimpleName())
                    .append("(")
                    .append(constructor.getParameterCount())
                    .append(" 个参数)");
        }
        return type.getSimpleName() + "：有 " + constructors.length + " 个构造函数（" + names
                + "），但都没有标 @Autowired，也没有无参构造函数 —— "
                + "Spring 会报 'No default constructor found' 并中止启动";
    }

    /**
     * 扫描 classpath 上带 {@code @Component} 的类。
     *
     * <p>{@link AnnotationTypeFilter} 默认会考虑元注解，所以 {@code @Service}、
     * {@code @Repository}、{@code @RestController}、{@code @Configuration} 都会被一并收进来。</p>
     */
    private List<Class<?>> scanBeans() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));

        ClassLoader classLoader = getClass().getClassLoader();
        List<Class<?>> beans = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            String className = definition.getBeanClassName();
            if (className == null || className.endsWith("package-info") || className.contains("module-info")) {
                continue;
            }
            // initialize=false：只反射看构造函数，不触发类的静态初始化，避免连带加载外部依赖
            try {
                beans.add(Class.forName(className, false, classLoader));
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException("扫描到却加载不了的类：" + className, e);
            }
        }
        return beans;
    }
}
