package com.smartanime.client;

import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PotPlayer 启动器。
 *
 * <p>规格文档 5.4 已给出结论：{@code potplayer://} 自定义协议不可依赖（无法确认安装时会注册），
 * 可靠做法是后端用 {@link ProcessBuilder} 直接拉起 exe，本类就按这个方案实现。</p>
 *
 * <p>exe 定位按优先级三级：配置项 → 注册表 → 默认安装路径。
 * 三级都失败时返回 empty 而不是抛异常，让「播放状态」接口能把探测结果如实回显给用户。</p>
 */
@Slf4j
@Component
public class PotPlayerLauncher {

    /** 注册表值形如：ProgramPath    REG_SZ    C:\Program Files\DAUM\PotPlayer\PotPlayerMini64.exe */
    private static final Pattern REG_VALUE = Pattern.compile("REG_SZ\\s+(.+\\.exe)\\s*$", Pattern.CASE_INSENSITIVE);

    /** 注册表位置（规格实测：PotPlayer 64 位安装会写这个键） */
    private static final String REG_KEY = "HKCU\\Software\\DAUM\\PotPlayer64";
    private static final String REG_VALUE_NAME = "ProgramPath";

    /** 默认安装路径，64 位优先 */
    private static final List<String> DEFAULT_PATHS = List.of(
            "C:\\Program Files\\DAUM\\PotPlayer\\PotPlayerMini64.exe",
            "C:\\Program Files (x86)\\DAUM\\PotPlayer\\PotPlayerMini.exe");

    private final AppProperties properties;

    /** 探测结果缓存：注册表读取有进程开销，但用户装/卸载播放器后要能重新探测，所以用 volatile + 失败不缓存 */
    private volatile String cachedPath;

    public PotPlayerLauncher(AppProperties properties) {
        this.properties = properties;
    }

    // ------------------------------------------------------------------
    // 定位
    // ------------------------------------------------------------------

    /**
     * 定位 PotPlayer 可执行文件。
     *
     * @return exe 绝对路径；找不到时返回 empty
     */
    public Optional<String> locatePlayer() {
        // 1. 配置项优先：用户显式指定的路径应当压倒一切自动探测
        String configured = properties.getPlayer().getPotplayerPath();
        if (configured != null && !configured.isBlank()) {
            if (isExecutable(configured)) {
                return Optional.of(configured);
            }
            log.warn("配置的 PotPlayer 路径不存在，将继续自动探测：{}", configured);
        }

        if (cachedPath != null && isExecutable(cachedPath)) {
            return Optional.of(cachedPath);
        }

        // 2. 注册表：只在 Windows 上执行 reg query，其他平台直接跳过
        Optional<String> fromRegistry = readFromRegistry();
        if (fromRegistry.isPresent()) {
            cachedPath = fromRegistry.get();
            return fromRegistry;
        }

        // 3. 默认安装路径
        for (String path : DEFAULT_PATHS) {
            if (isExecutable(path)) {
                cachedPath = path;
                return Optional.of(path);
            }
        }
        return Optional.empty();
    }

    /**
     * 读注册表 HKCU\Software\DAUM\PotPlayer64 的 ProgramPath。
     *
     * <p>用 {@code reg query} 而不是 JNA/JNI：这是一个本地小工具，
     * 为了读一个注册表值引原生调用库并不划算，命令行输出格式也很稳定。</p>
     */
    private Optional<String> readFromRegistry() {
        if (!isWindows()) {
            return Optional.empty();
        }
        try {
            Process process = new ProcessBuilder("reg", "query", REG_KEY, "/v", REG_VALUE_NAME)
                    .redirectErrorStream(true)
                    .start();
            StringBuilder output = new StringBuilder();
            // reg.exe 在中文 Windows 上用 GBK 输出，按默认字符集读才不会把路径读成乱码
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append('\n');
                }
            }
            process.waitFor();
            Matcher matcher = REG_VALUE.matcher(output.toString());
            while (matcher.find()) {
                String path = matcher.group(1).trim();
                if (isExecutable(path)) {
                    log.info("从注册表定位到 PotPlayer：{}", path);
                    return Optional.of(path);
                }
            }
        } catch (Exception e) {
            // 注册表里没有这个键是常态（比如用户装了别的播放器），不必打扰用户
            log.debug("读取 PotPlayer 注册表失败：{}", e.getMessage());
        }
        return Optional.empty();
    }

    private boolean isExecutable(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        try {
            Path file = Paths.get(path.trim());
            return Files.isRegularFile(file);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public boolean isAvailable() {
        return locatePlayer().isPresent();
    }

    /** 供健康检查回显的说明文本 */
    public String describe() {
        return locatePlayer().map(path -> "已探测到：" + path)
                .orElse("未找到 PotPlayer，请在 app.player.potplayer-path 显式指定");
    }

    // ------------------------------------------------------------------
    // 启动
    // ------------------------------------------------------------------

    /**
     * 拉起 PotPlayer 播放指定文件。
     *
     * <p>只下发「文件路径 + /autoplay（可选 /seek、/sub）」这几个开关。
     * 为什么不带窗口标题，见方法内关于 /title 的注释。</p>
     *
     * @param filePath     视频文件绝对路径，必填
     * @param seekSeconds  起播定位秒数，可为空
     * @param subtitlePath 字幕文件路径，可为空
     */
    public Played launch(String filePath, Integer seekSeconds, String subtitlePath) {
        if (filePath == null || filePath.isBlank()) {
            throw new BizException("播放文件路径不能为空");
        }
        String playerPath = locatePlayer().orElseThrow(() -> BizException.external(
                "未找到 PotPlayer，请在配置 app.player.potplayer-path 中指定 exe 路径，"
                        + "或把 PotPlayer 安装到默认目录"));

        Path file = Paths.get(filePath);
        if (!Files.isRegularFile(file)) {
            throw BizException.notFound("文件不存在或不是普通文件：" + filePath);
        }

        List<String> command = new ArrayList<>();
        command.add(playerPath);
        command.add(filePath);
        // /autoplay：打开即播放，省去用户再按一次空格
        command.add("/autoplay");
        if (seekSeconds != null && seekSeconds > 0) {
            command.add("/seek=" + formatTime(seekSeconds));
        }
        if (subtitlePath != null && !subtitlePath.isBlank()) {
            // 注意：这个开关从未在本机实测过——当前全项目也没有任何地方会给 subtitlePath 赋值，
            // 也就是这段分支还从没被走过。真要启用外挂字幕，先手工验一遍它确实被 PotPlayer 识别，
            // 理由见下面关于 /title 的注释。
            command.add("/sub=" + subtitlePath);
        }
        String extraArgs = properties.getPlayer().getExtraArgs();
        if (extraArgs != null && !extraArgs.isBlank()) {
            for (String arg : extraArgs.trim().split("\\s+")) {
                if (!arg.isBlank()) {
                    // 配置里加的额外参数同样受「不被识别的开关会被拼进文件名」影响，加之前请自己先验
                    command.add(arg);
                }
            }
        }

        // 这里曾经还下发过一个 /title=<窗口标题>，2026-09-20 实测证明必须去掉。
        //
        // PotPlayer 解析命令行并不是标准 argv，更像是「把认得的开关摘掉，剩下的一股脑当作要打开的文件」。
        // /autoplay 它认得，会被正常摘掉；/title= 它不认——于是那个参数被原样留下，与文件路径用空格
        // 拼成了一个新路径：
        //     F:\Anime\[ANi] xxx.mp4 /title=魔都精兵的奴隶 第2季 第12集
        // 播放器于是去打开这个并不存在的「文件」，弹出「无法找到该文件 / 该文件不存在或被锁定」
        // 以及「在渲染下列 Pin 时失败了」。
        //
        // 阴险的地方在于后端这边完全看不出问题：文件确实存在（Files.isRegularFile 走的是 Java 的正常
        // 路径），进程也确实起来了，日志干净、接口 200。所以**以后往这条命令行上加任何开关，都必须先
        // 手工实测一次**，不能照搬「开源项目里是这么写的」。窗口标题只是锦上添花，不值得为它冒这个险。
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            // 播放器的工作目录设成视频所在目录，避免它把播单/截图等文件丢到后端进程目录里
            File parent = file.toAbsolutePath().getParent().toFile();
            if (parent.isDirectory()) {
                builder.directory(parent);
            }
            // 子进程的输出去向必须有个明确交代，不能留成 ProcessBuilder 默认的「管道」。
            //
            // 默认情况下会为子进程建两条管道，而这里从来没人读它们：播放器往里面写日志，
            // 缓冲区（Windows 上只有几 KB）一写满，它就会永久阻塞在写操作上。GUI 程序的主线程
            // 一停摆，Windows 就把窗口标成「未响应」——用户看到的是「点了播放，播放器弹出来就卡死」。
            // 另外，启动子进程会让它继承父进程当前打开的句柄，正在处理的 HTTP 连接也会被带过去，
            // 于是连接在我们这侧关掉之后仍然不算真正关闭，浏览器会一直等下去。
            //
            // 播放器的输出对我们没有任何用处，直接丢弃是最省事也最稳妥的处置。
            builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            long startedAt = System.nanoTime();
            Process process = builder.start();
            log.info("已启动 PotPlayer 播放（pid={}，start() 用时 {} ms）：{}",
                    process.pid(), (System.nanoTime() - startedAt) / 1_000_000, filePath);
            // 打印完整命令行：万一播放器仍然卡住，这几行是判断「参数问题还是启动方式问题」的依据
            log.debug("命令行：{}", String.join(" ", command));
            return new Played(playerPath, filePath);
        } catch (Exception e) {
            throw BizException.external("启动 PotPlayer 失败：" + e.getMessage(), e);
        }
    }

    /** 秒 → HH:MM:SS，对应用户实测可用的 /seek= 参数格式 */
    public static String formatTime(int totalSeconds) {
        int seconds = Math.max(0, totalSeconds);
        return String.format("%02d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60);
    }

    /** 启动结果，把「实际用了哪个 exe」回传给接口，便于用户确认探测是否正确 */
    public record Played(String playerPath, String filePath) {
    }
}
