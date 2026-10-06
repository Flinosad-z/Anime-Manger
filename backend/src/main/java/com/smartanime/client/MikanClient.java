package com.smartanime.client;

import com.smartanime.common.BizException;
import com.smartanime.config.AppProperties;
import com.smartanime.dto.MikanBangumiDetail;
import com.smartanime.dto.MikanEpisodeDetail;
import com.smartanime.dto.MikanRssItem;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.net.ssl.SSLException;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * mikan（蜜柑计划）客户端。
 *
 * <p>规格文档 5.1 已实测确认：mikan 没有 JSON API，只有 RSS 与 HTML，且全部匿名可访问。
 * 因此这个类的职责是两件事——拉 RSS 拿到资源清单，抓 HTML 拿到 RSS 里没有的磁力链接与元数据。</p>
 *
 * <p>三个必须遵守的实现约束（都来自实测结论）：</p>
 * <ol>
 *   <li>RSS 的 {@code <torrent>} 元素带命名空间，且命名空间 URI 会随域名变化，
 *       所以用 {@code namespaceAware=false} 解析，按 local name 匹配；</li>
 *   <li>RSS 不含磁力链接，只有 .torrent 地址和 infoHash，磁力必须回抓单集页；</li>
 *   <li>HTML 里的实体（{@code &amp;}）不会像 XML 那样被自动还原成可直接使用的形式，
 *       取 href 后要显式反转义。</li>
 * </ol>
 */
@Slf4j
@Component
public class MikanClient {

    /** 从 /Home/Episode/{hash} 里抠出 40 位 infoHash */
    private static final Pattern INFO_HASH_IN_URL = Pattern.compile("/Episode/([0-9a-fA-F]{40})");

    /** 从 CSS background-image 中抠出图片地址 */
    private static final Pattern BACKGROUND_URL = Pattern.compile("url\\(['\"]?([^'\")]+)['\"]?\\)");

    /** 字幕组 class 形如 "subgroup-name subgroup-392" */
    private static final Pattern SUBGROUP_CLASS = Pattern.compile("subgroup-(\\d+)");

    private static final Pattern BGM_SUBJECT = Pattern.compile("subject/(\\d+)");

    private static final Map<String, Integer> WEEKDAY_MAP = Map.of(
            "星期一", 1, "星期二", 2, "星期三", 3, "星期四", 4,
            "星期五", 5, "星期六", 6, "星期日", 7, "星期天", 7, "每週一", 1);

    /**
     * 建立连接的等待上限。
     *
     * <p>与 {@code app.mikan.timeout}（单次请求的读取上限）是两件事，不要合并：
     * 连接一直建不起来要尽早失败、好去试下一个域名；而连接已经建好之后，
     * 慢一点的响应应该给足时间。</p>
     */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    private final AppProperties properties;
    private final HttpClient httpClient;

    /**
     * Spring 走这一个。
     *
     * <p>{@code @Autowired} 不是多余的点缀：类上还有下面那个双参构造函数，
     * 而 Spring 只在「构造函数唯一」时才隐式选用它，否则必须由 {@code @Autowired} 明确指定 ——
     * 少了这个标注，Spring 会转去找无参构造函数并报 {@code No default constructor found}，
     * 应用直接启动失败（2026-10-04 真发生过一次）。</p>
     *
     * <p>「要不要走代理」由 {@link HttpClients} 按 {@code app.mikan.proxy} 决定，
     * 与 Bangumi 共用同一份规则。</p>
     */
    @Autowired
    public MikanClient(AppProperties properties) {
        this(properties, HttpClients.build(CONNECT_TIMEOUT, properties.getMikan().getProxy(), "mikan"));
    }

    /**
     * 供测试注入假客户端用。
     *
     * <p>留着这个口子是为了能验证「证书失败最终有没有带着正确的提示传出去」——
     * 只测 {@link #describeRequestFailure} 是测不到这件事的，
     * 而「逻辑写对了却没接进调用链」正是这个项目栽过跟头的地方。</p>
     */
    MikanClient(AppProperties properties, HttpClient httpClient) {
        this.properties = properties;
        this.httpClient = httpClient;
    }

    // ------------------------------------------------------------------
    // RSS 接口
    // ------------------------------------------------------------------

    /**
     * 关键词搜索 RSS。
     *
     * <p>规格实测：单次最多返回 100 条，所以这里的返回值天然是「前 100 条」，
     * 分页由上层在内存中做，不需要也不应该反复请求。</p>
     */
    public List<MikanRssItem> searchByKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String path = "/RSS/Search?searchstr=" + URLEncoder.encode(keyword.trim(), StandardCharsets.UTF_8);
        return parseRss(fetchString(path));
    }

    /**
     * 番组订阅 RSS。subgroupId 为空表示不限字幕组。
     */
    public List<MikanRssItem> bangumiRss(int mikanBangumiId, Integer subgroupId) {
        StringBuilder path = new StringBuilder("/RSS/Bangumi?bangumiId=").append(mikanBangumiId);
        if (subgroupId != null && subgroupId > 0) {
            path.append("&subgroupid=").append(subgroupId);
        }
        return parseRss(fetchString(path.toString()));
    }

    /**
     * 个人订阅 RSS（需要配置 app.mikan.rss-token）。
     */
    public List<MikanRssItem> myBangumiRss() {
        String token = properties.getMikan().getRssToken();
        if (token == null || token.isBlank()) {
            log.debug("未配置 mikan rss-token，跳过个人订阅 RSS");
            return List.of();
        }
        return parseRss(fetchString("/RSS/MyBangumi?token=" + token));
    }

    // ------------------------------------------------------------------
    // HTML 接口
    // ------------------------------------------------------------------

    /**
     * 抓取单集页，拿到磁力链接等 RSS 里没有的信息。
     */
    public MikanEpisodeDetail fetchEpisodeDetail(String infoHash) {
        if (infoHash == null || !infoHash.matches("[0-9a-fA-F]{40}")) {
            throw new BizException("infoHash 格式不合法：" + infoHash);
        }
        Fetched fetched = fetchBytes("/Home/Episode/" + infoHash);
        Document doc = parseDocument(fetched);
        MikanEpisodeDetail detail = new MikanEpisodeDetail();
        detail.setInfoHash(infoHash.toLowerCase());

        Element titleEl = doc.selectFirst("p.episode-title");
        if (titleEl != null) {
            // Jsoup 的 text() 已经还原了实体，这里再走一次 unescape 是为了应对
            // 页面把实体二次转义（&amp;#91;）的情况，代价只是一次幂等操作
            detail.setTitle(Entities.unescape(titleEl.text()).trim());
        }

        Element magnetEl = doc.selectFirst("a.episode-btn[href^=magnet:]");
        if (magnetEl != null) {
            // 页面里是 &amp; 转义形式，不反转义拿去给 qBittorrent 会解析失败
            detail.setMagnet(Entities.unescape(magnetEl.attr("href")).trim());
        }

        Element torrentEl = doc.selectFirst("a.episode-btn[href$=.torrent]");
        if (torrentEl != null) {
            // torrent 链接是相对路径，必须拼上当前生效域名
            detail.setTorrentUrl(toAbsolute(fetched.baseUrl(), torrentEl.attr("href")));
        }

        for (Element info : doc.select("p.bangumi-info")) {
            String text = info.text();
            if (text.contains("字幕组")) {
                Element a = info.selectFirst("a[href*=PublishGroup]");
                detail.setSubgroup(a != null ? a.text().trim() : text.replaceAll(".*字幕组[：:]", "").trim());
            }
            if (text.contains("文件大小")) {
                detail.setSizeText(text.replaceAll(".*文件大小[：:]", "").trim());
            }
        }
        if (detail.getTitle() == null && detail.getMagnet() == null) {
            throw BizException.external("mikan 单集页解析失败，页面结构可能已变更：" + infoHash);
        }
        return detail;
    }

    /**
     * 只取磁力链接，供「按需抓取」接口与自动下载复用。
     */
    public Optional<String> fetchMagnet(String infoHash) {
        return Optional.ofNullable(fetchEpisodeDetail(infoHash).getMagnet());
    }

    /**
     * 抓取番剧详情页。
     *
     * <p>注意返回对象里没有日文名 / 简介 / 总集数——规格已确认 mikan 页面没有这三项，
     * 它们由 BangumiClient 补充。</p>
     */
    public MikanBangumiDetail fetchBangumiDetail(int mikanBangumiId) {
        Fetched fetched = fetchBytes("/Home/Bangumi/" + mikanBangumiId);
        Document doc = parseDocument(fetched);

        MikanBangumiDetail detail = new MikanBangumiDetail();
        detail.setBangumiId(mikanBangumiId);

        Element titleEl = doc.selectFirst("p.bangumi-title");
        if (titleEl != null) {
            detail.setTitle(Entities.unescape(titleEl.text()).trim());
        }

        Element posterEl = doc.selectFirst("div.bangumi-poster[style]");
        if (posterEl != null) {
            Matcher matcher = BACKGROUND_URL.matcher(posterEl.attr("style"));
            if (matcher.find()) {
                detail.setCoverUrl(toAbsolute(fetched.baseUrl(), matcher.group(1)));
            }
        }

        for (Element info : doc.select("p.bangumi-info")) {
            String text = info.text();
            Matcher weekday = Pattern.compile("放送日期[：:]\\s*(\\S+)").matcher(text);
            if (weekday.find()) {
                detail.setAirWeekday(WEEKDAY_MAP.get(weekday.group(1).trim()));
            }
            Matcher start = Pattern.compile("放送开始[：:]\\s*([\\d/\\-]+)").matcher(text);
            if (start.find()) {
                detail.setAirDate(parseDate(start.group(1).trim()));
            }
            Element bgmLink = info.selectFirst("a[href*=bgm.tv]");
            if (bgmLink != null && detail.getBangumiIdOnBgm() == null) {
                Matcher subject = BGM_SUBJECT.matcher(bgmLink.attr("href"));
                if (subject.find()) {
                    detail.setBangumiIdOnBgm(Integer.parseInt(subject.group(1)));
                }
            }
        }

        // 字幕组列表：一个番组可能被多个字幕组做，页面上每个组一个 a.subgroup-name
        Map<Integer, MikanBangumiDetail.MikanSubgroup> subgroups = new LinkedHashMap<>();
        for (Element a : doc.select("a.subgroup-name")) {
            Matcher gid = SUBGROUP_CLASS.matcher(a.className());
            if (!gid.find()) {
                continue;
            }
            MikanBangumiDetail.MikanSubgroup subgroup = new MikanBangumiDetail.MikanSubgroup();
            subgroup.setSubgroupId(Integer.parseInt(gid.group(1)));
            subgroup.setName(a.text().trim());
            subgroups.put(subgroup.getSubgroupId(), subgroup);
        }
        detail.setSubgroups(new ArrayList<>(subgroups.values()));

        if (detail.getTitle() == null) {
            throw BizException.external("mikan 番组页解析失败，页面结构可能已变更：" + mikanBangumiId);
        }
        return detail;
    }

    // ------------------------------------------------------------------
    // RSS 解析
    // ------------------------------------------------------------------

    /**
     * 解析 RSS XML。
     *
     * <p>{@code setNamespaceAware(false)} 是整个解析的关键：mikan 的 {@code <torrent>} 属于
     * {@code https://mikanime.tv/0.1/} 命名空间，而这个 URI 会跟着域名变
     * （换成 mikanani.me 就是另一个 URI）。开启命名空间感知后按 URI 取元素，
     * 一切到备用域名就会解析不到；关掉之后所有元素都按 local name 匹配，域名怎么换都不影响。</p>
     */
    private List<MikanRssItem> parseRss(String xml) {
        List<MikanRssItem> items = new ArrayList<>();
        if (xml == null || xml.isBlank()) {
            return items;
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            // 只解析可信度有限的第三方 XML，按 OWASP 建议关掉外部实体，防止 XXE
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();

            // 用字符流而非字节流送入，避免 XML 声明里的编码与实际响应编码不一致导致乱码
            org.w3c.dom.Document doc = builder.parse(new InputSource(new StringReader(xml)));
            NodeList nodeList = doc.getElementsByTagName("item");
            for (int i = 0; i < nodeList.getLength(); i++) {
                MikanRssItem item = mapRssItem((org.w3c.dom.Element) nodeList.item(i));
                if (item != null && item.getInfoHash() != null) {
                    items.add(item);
                }
            }
        } catch (Exception e) {
            throw BizException.external("mikan RSS 解析失败：" + e.getMessage(), e);
        }
        // RSS 顺序不保证按时间，统一按发布时间倒序，让「最新一集」永远在最前
        items.sort(Comparator.comparing(MikanRssItem::getPublishedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return items;
    }

    private MikanRssItem mapRssItem(org.w3c.dom.Element itemNode) {
        MikanRssItem item = new MikanRssItem();

        String title = firstText(itemNode, "title");
        if (title == null) {
            title = firstText(itemNode, "guid");
        }
        item.setRawTitle(title);

        // 链接里嵌着 infoHash，这是全流程唯一的资源标识
        String link = firstDirectChildText(itemNode, "link");
        if (link == null) {
            link = firstText(itemNode, "link");
        }
        if (link != null) {
            item.setEpisodeUrl(link);
            Matcher matcher = INFO_HASH_IN_URL.matcher(link);
            if (matcher.find()) {
                item.setInfoHash(matcher.group(1).toLowerCase());
            }
        }

        // torrent 子树：精确字节数与发布时间都在这里
        NodeList torrentNodes = itemNode.getElementsByTagName("torrent");
        if (torrentNodes.getLength() > 0) {
            org.w3c.dom.Element torrent = (org.w3c.dom.Element) torrentNodes.item(0);
            String contentLength = firstText(torrent, "contentLength");
            if (contentLength != null) {
                try {
                    item.setSizeBytes(Long.parseLong(contentLength.trim()));
                } catch (NumberFormatException e) {
                    log.debug("contentLength 非法：{}", contentLength);
                }
            }
            String pubDate = firstText(torrent, "pubDate");
            item.setPublishedAt(parseDateTime(pubDate));
        }

        // enclosure：属性顺序是 type → length → url，所以必须按属性名取而不是按下标
        NodeList enclosureNodes = itemNode.getElementsByTagName("enclosure");
        if (enclosureNodes.getLength() > 0) {
            org.w3c.dom.Element enclosure = (org.w3c.dom.Element) enclosureNodes.item(0);
            String url = enclosure.getAttribute("url");
            if (url != null && !url.isBlank()) {
                item.setTorrentUrl(url);
            }
            if (item.getSizeBytes() == null) {
                String length = enclosure.getAttribute("length");
                if (length != null && !length.isBlank()) {
                    try {
                        item.setSizeBytes(Long.parseLong(length.trim()));
                    } catch (NumberFormatException ignored) {
                        // 拿不到精确字节数就退回到描述文本解析
                    }
                }
            }
        }

        // 兜底：描述文本里的 "[528.39 MB]"
        if (item.getSizeBytes() == null) {
            item.setSizeBytes(MikanTitleParser.parseSizeText(firstText(itemNode, "description")));
        }

        // 标题正则解析
        MikanTitleParser.ParsedTitle parsed = MikanTitleParser.parse(title);
        item.setSubgroup(parsed.getSubgroup());
        item.setTitleCn(parsed.getTitleCn());
        item.setTitleJp(parsed.getTitleJp());
        item.setEpisodeNo(parsed.getEpisodeNo());
        item.setEpisodeRange(parsed.getEpisodeRange());
        item.setLanguage(parsed.getLanguage());
        item.setResolution(parsed.getResolution());
        item.setFormat(parsed.getFormat());
        return item;
    }

    /** 取直接子元素的文本，避免把 torrent 子树里的同名元素误当外层字段 */
    private String firstDirectChildText(org.w3c.dom.Element parent, String tag) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && tag.equals(node.getNodeName())) {
                String text = node.getTextContent();
                return text == null ? null : text.trim();
            }
        }
        return null;
    }

    private String firstText(org.w3c.dom.Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return null;
        }
        String text = list.item(0).getTextContent();
        return text == null ? null : text.trim();
    }

    /** mikan 的 pubDate 形如 2023-07-09T02:15:47.286，无时区，按本地时间直接读 */
    private LocalDateTime parseDateTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String value = text.trim();
        try {
            if (value.length() > 19) {
                value = value.substring(0, 19);
            }
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (Exception e) {
            log.debug("pubDate 解析失败：{}", text);
            return null;
        }
    }

    /** mikan 的放送开始形如 10/10/2022 */
    private LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            String[] parts = text.trim().split("/");
            if (parts.length == 3) {
                int first = Integer.parseInt(parts[0]);
                int second = Integer.parseInt(parts[1]);
                int year = Integer.parseInt(parts[2]);
                // 页面是 M/d/yyyy；但某些区域显示 D/M/yyyy，用「谁大于 12 谁是日」兜底
                int month = first;
                int day = second;
                if (first > 12 && second <= 12) {
                    month = second;
                    day = first;
                }
                return LocalDate.of(year, month, day);
            }
            return LocalDate.parse(text.trim());
        } catch (Exception e) {
            log.debug("放送日期解析失败：{}", text);
            return null;
        }
    }

    // ------------------------------------------------------------------
    // HTTP 基础设施
    // ------------------------------------------------------------------

    /** 一次 HTTP 抓取的结果：正文 + 实际生效的域名（用于把相对链接补成绝对地址） */
    private record Fetched(byte[] body, String baseUrl) {
    }

    /**
     * 把请求失败翻译成一句能照着做的提示。
     *
     * <p>2026-10-04 用户报「发现资源」报错，提示是
     * {@code mikan 请求异常：https://mikanime.tv/RSS/Search?…：(certificate_unknown)
     * PKIX path building failed}，而同一个地址在浏览器里抓得好好的。实测下来真相是
     * <b>本机网络的 DNS 把 mikan 的域名污染了</b>：系统解析器把 {@code mikanime.tv} 指到九个
     * 与该站无关的 IP，其中一个出示的是自签名证书（SAN 只有 localhost / 127.0.0.1），
     * 请求它会被 302 到 m.baidu.com；换成加密 DNS 问同一个域名，拿到的才是 Cloudflare 的真实地址，
     * 直连过去返回 200 和完整 RSS。浏览器多半开着「安全 DNS」，绕过了被污染的解析器。</p>
     *
     * <p>也就是说这跟 mikan 没关系，可原来那句「mikan 请求异常」加上一串 PKIX 的内部信息，
     * 会让人去查 mikan 或者查程序 —— 又一个「提示把人指错方向」。证书这类失败单独说清楚。</p>
     */
    /**
     * 「本机浏览器能打开、后端却打不开」时最该先查的两件事，两种失败都要说。
     *
     * <p>写成常量是因为它们是同一批反复出现的坑，散在两条分支里早晚会各说各的。</p>
     */
    private static final String DNS_POISON_HINT =
            "本机 DNS 可能被污染：对比 `nslookup mikanime.tv` 与 `nslookup mikanime.tv 223.5.5.5`，"
                    + "两次结果不一致就是它";

    private static final String PROXY_HINT =
            "若你平时靠 Clash 之类的工具访问 mikan，请检查 `app.mikan.proxy` 有没有配上代理地址"
                    + "（例如 http://127.0.0.1:7890）——那类工具的「系统代理」只对浏览器生效，"
                    + "Java 默认不使用系统代理，所以浏览器能打开并不代表后端能打开";

    static String describeRequestFailure(String url, Exception error) {
        String reason = reasonOf(error);
        if (looksLikeCertificateFailure(error)) {
            return "mikan 请求失败：" + url + " —— TLS 握手失败，对方出示的证书不受信任。"
                    + "这多半不是 mikan 的问题，而是本机网络把这个域名解析到了别的服务器"
                    + "（那边拿不出 mikan 的证书），也可能是有软件在做 HTTPS 中间人拦截。"
                    + "排查方向：① " + DNS_POISON_HINT + "；② " + PROXY_HINT + "；"
                    + "③ 不要用「关掉证书校验」来绕 —— 那会让中间人劫持静默生效，"
                    + "你无从知道拿到手的还是不是 mikan 的数据。"
                    + "（原始错误：" + reason + "）";
        }
        // 其余失败照原样报，只在后面附上排查方向：连接超时既可能是域名真的不通，
        // 也可能是被污染到了黑洞地址上，从异常本身分不出来，所以只给检查办法、不下结论
        return "mikan 请求异常：" + url + "：" + reason
                + "。（若同一个地址在浏览器里能打开：" + DNS_POISON_HINT + "；" + PROXY_HINT + "。）";
    }

    /**
     * 这次失败是不是「TLS 没能建立起信任」这一类。
     *
     * <p>顺着 cause 链找，而不是只看最外层：HttpClient 经常把证书错误裹在别的
     * {@code IOException} 里，只看外层会漏掉。</p>
     */
    private static boolean looksLikeCertificateFailure(Throwable error) {
        Throwable current = error;
        // 限个深度，同时用 identity 判断防止自引用的异常链把这里转成死循环
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (current instanceof SSLException || current instanceof CertificateException) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && (message.contains("PKIX path building failed")
                    || message.contains("unable to find valid certification path")
                    || message.contains("certificate_unknown"))) {
                return true;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return false;
    }

    /** 取一句能看的失败原因；message 可能是 null（ConnectException 就是），直接拼会得到「：null」 */
    private static String reasonOf(Throwable error) {
        if (error == null) {
            return "未知原因";
        }
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    private String fetchString(String path) {
        return new String(fetchBytes(path).body(), StandardCharsets.UTF_8);
    }

    /**
     * 把响应字节交给 Jsoup 解析。
     *
     * <p>刻意传入字节流而不是先转成 String：mikan 页面的编码由 meta 标签声明，
     * 交给 Jsoup 从字节流里自行探测，比后端先按固定编码解码更稳。</p>
     */
    private Document parseDocument(Fetched fetched) {
        try {
            return Jsoup.parse(new java.io.ByteArrayInputStream(fetched.body()), null, fetched.baseUrl());
        } catch (java.io.IOException e) {
            throw BizException.external("mikan 页面解析失败：" + e.getMessage(), e);
        }
    }

    /**
     * 带域名降级的 GET。
     *
     * <p>主域名在部分地区不可达，所以逐个域名尝试；全部失败才抛错。
     * 这样做的前提是 mikan 主备站内容一致（实测一致），降级不会拿到不同结果。</p>
     */
    private Fetched fetchBytes(String path) {
        List<String> domains = new ArrayList<>();
        if (notBlank(properties.getMikan().getPrimaryDomain())) {
            domains.add(trimSlash(properties.getMikan().getPrimaryDomain()));
        }
        if (notBlank(properties.getMikan().getFallbackDomain())) {
            String fallback = trimSlash(properties.getMikan().getFallbackDomain());
            if (!domains.contains(fallback)) {
                domains.add(fallback);
            }
        }
        BizException lastError = null;
        for (String domain : domains) {
            String url = domain + path;
            try {
                return new Fetched(getBytesWithRetry(url), domain);
            } catch (BizException e) {
                lastError = e;
                log.warn("mikan 请求失败，尝试下一个域名：{} -> {}", url, e.getMessage());
            } catch (Exception e) {
                lastError = BizException.external(describeRequestFailure(url, e), e);
                // 只打一行、不带堆栈：连接超时是「主域名被墙」的常态表现（见 README），
                // 属于已被处理的预期情况，而它每次请求都会发生。带堆栈打会让日志被刷满，
                // 反而盖住真正的问题。堆栈降到 DEBUG，需要排查时调级别即可看到。
                log.warn("mikan 请求异常，尝试下一个域名：{} -> {}: {}", url,
                        e.getClass().getSimpleName(), e.getMessage());
                log.debug("mikan 请求异常详情：{}", url, e);
            }
        }
        throw lastError != null ? lastError : BizException.external("mikan 请求失败：没有可用域名");
    }

    /**
     * 单域名请求，遇到 429 时按 Retry-After 等待后重试一次。
     *
     * <p>只重试一次而不是无限重试：mikan 限流时无限重试会把 IP 打进更长的冷却期，
     * 快速失败并切到备用域名反而更容易成功。</p>
     */
    private byte[] getBytesWithRetry(String url) throws Exception {
        int attempts = 0;
        while (true) {
            attempts++;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(encodeUrl(url)))
                    .timeout(properties.getMikan().getTimeout())
                    .header("User-Agent", properties.getMikan().getUserAgent())
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 200) {
                return response.body();
            }
            if (status == 429 && attempts == 1) {
                long waitSeconds = parseRetryAfter(response);
                log.warn("mikan 触发限流(429)，等待 {} 秒后重试：{}", waitSeconds, url);
                Thread.sleep(waitSeconds * 1000);
                continue;
            }
            throw BizException.external("mikan 返回 HTTP " + status + "：" + url);
        }
    }

    /** Retry-After 可能是秒数也可能是 HTTP 日期，两种都要认；上限 10 秒避免接口长时间挂住 */
    private long parseRetryAfter(HttpResponse<?> response) {
        Optional<String> header = response.headers().firstValue("Retry-After");
        long seconds = 5;
        if (header.isPresent()) {
            String value = header.get().trim();
            try {
                seconds = Long.parseLong(value);
            } catch (NumberFormatException e) {
                try {
                    java.time.ZonedDateTime retryAt = java.time.ZonedDateTime.parse(value,
                            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME);
                    seconds = java.time.Duration.between(java.time.ZonedDateTime.now(), retryAt).getSeconds();
                } catch (Exception ignored) {
                    // 解析不出来就用默认 5 秒
                }
            }
        }
        return Math.max(1, Math.min(seconds, 10));
    }

    /** URL 里可能带未编码的中文（例如直接拼进去的搜索词），统一做一次安全编码 */
    private String encodeUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (uri.getRawQuery() == null) {
                return url;
            }
            return url;
        } catch (Exception e) {
            // URI.create 失败通常是非 ASCII 字符导致，退回用 URL 构造器做一次编码
            try {
                return new java.net.URL(url).toURI().toASCIIString();
            } catch (Exception ex) {
                return url;
            }
        }
    }

    private String toAbsolute(String baseUrl, String href) {
        if (href == null || href.isBlank()) {
            return null;
        }
        if (href.startsWith("http://") || href.startsWith("https://")) {
            return href;
        }
        return href.startsWith("/") ? baseUrl + href : baseUrl + "/" + href;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trimSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    /** 当前可用的主域名，供外部拼接展示用链接 */
    public String primaryDomain() {
        return trimSlash(properties.getMikan().getPrimaryDomain());
    }

    /**
     * 连通性探测的结果。
     *
     * <p>{@code usingFallback} 单独作为字段而不是只写进 {@code detail} 文本里，
     * 是为了让调用方能据此把 mikan 标成 DEGRADED（黄）而不是 UP（绿）——
     * 主域被墙这件事用户需要一眼看见。靠字符串匹配「已降级」来判断是脆的，
     * 改一个字就会静默失效。</p>
     */
    public record Connectivity(boolean usingFallback, String detail) {

        public static Connectivity up(String detail) {
            return new Connectivity(false, detail);
        }

        public static Connectivity degraded(String detail) {
            return new Connectivity(true, detail);
        }
    }

    /**
     * 连通性探测，供 /api/system/health 使用。
     *
     * <p>走完整的域名降级链路，所以结果里会带上「实际是哪个域名通的」——
     * 用户看到主域名被墙时能立刻明白发生了什么，而不是一句笼统的「mikan 不可用」。</p>
     */
    public Connectivity ping() {
        Fetched fetched = fetchBytes("/");
        String domain = fetched.baseUrl();
        boolean usingFallback = !trimSlash(properties.getMikan().getPrimaryDomain()).equals(domain);
        return usingFallback
                ? Connectivity.degraded("可用（已降级到备用域名 " + domain + "）")
                : Connectivity.up("可用（" + domain + "）");
    }

    /** 便捷方法：抓取任意 mikan 路径（供番剧页降级等场景复用） */
    public Document fetchDocument(String path) {
        return parseDocument(fetchBytes(path));
    }

    /** 便捷方法：把相对链接补成绝对地址（对外暴露给 Service 用） */
    public String absoluteUrl(String baseUrl, String href) {
        return toAbsolute(baseUrl, href);
    }

    /** 便捷方法：元素文本里的 HTML 实体反转义 */
    public static String unescapeHtml(String text) {
        return text == null ? null : Entities.unescape(text);
    }

    /** 供 Service 复用的选择器执行入口，避免把 Jsoup 依赖泄漏到业务层之外 */
    public static Elements select(Document document, String cssQuery) {
        return document.select(cssQuery);
    }
}
