package com.smartanime.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartanime.common.BizException;
import com.smartanime.dto.AiChatRequest;
import com.smartanime.dto.AiFilterRequest;
import com.smartanime.dto.AiFilterResult;
import com.smartanime.dto.AiHistoryDTO;
import com.smartanime.dto.AiMessageDTO;
import com.smartanime.dto.ConfirmResultDTO;
import com.smartanime.dto.PendingConfirmDTO;
import com.smartanime.service.DownloadService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * AI 助手：把 ChatClient + 工具 + 会话记忆组装起来，并以 SSE 流式推给前端。
 *
 * <p>事件协议按规格文档 4.7：{@code {"type":"text"}} / {@code {"type":"tool"}} / {@code {"type":"done"}}。
 * 额外增加了一个 {@code meta} 事件用于回传 conversationId —— 前端首次对话时并没有会话 ID，
 * 不告诉它的话，第二轮消息就会开启一个全新的会话，上下文直接断掉。</p>
 *
 * <p>工具调用事件在流式响应里是「尽力而为」的：Spring AI 内部执行工具时是否把带 tool_calls 的
 * 中间响应透传到流上，取决于具体版本实现。这里对每个响应都检查 toolCalls，
 * 有就推送——没有也不影响对话本身，只是前端少了一个「正在搜索」的可视化提示。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAssistantService {

    /** SSE 超时 5 分钟：足够长的多轮工具调用，又不会让连接永久挂着 */
    private static final long SSE_TIMEOUT_MS = 300_000L;

    private static final String SYSTEM_PROMPT = """
            你是「智能番剧库」的助手，帮用户管理本地番剧资源。用户的工作流是：
            在蜜柑计划(mikan)找资源 → qBittorrent 下载 → PotPlayer 播放。
            下载完的文件要归到一部番剧下才会进番剧库；没归属的任务在下载页显示为「未归类」。

            你可以调用以下工具：
            - searchResources：搜索番剧资源，返回 infoHash 等候选列表
            - downloadResource：把某个 infoHash 提交到 qBittorrent 下载
            - listLibrary：查看用户的番剧库
            - playEpisode：用 PotPlayer 播放某部番剧的某一集
            - getDownloadStatus：查看下载进度
            - listUnclassifiedDownloads：列出「下完了但还没归到任何番剧」的任务
            - createAnime：新建番剧（会先查重）
            - classifyDownload：把一个下载任务归到某部番剧下并入库
            - syncDownload：手动把任务同步入库
            - deleteDownload：删除下载任务。**它不会真的删**，见下面第 8 条

            工作原则：
            1. 用户说「下某一集」时，先用 searchResources 找到对应资源，确认集数与字幕组，
               再用 downloadResource 提交；不要凭空编造 infoHash。
            2. 用户明确要求下载时直接执行，不需要反复确认；但一次提交多个资源前要先说明。
            3. 搜索结果较多时，用一句话概括有哪些字幕组和版本，然后给出你的推荐，
               而不是把全部结果罗列出来。
            4. 番剧库里的「已看集数/总集数」用于回答「我看到第几集了」这类问题。
            5. 用户说「把没归类的合集归一下」时：先 listUnclassifiedDownloads 拿到 torrentHash
               和种子名；再从种子名判断这是哪部番剧；先 listLibrary 看库里有没有 ——
               有就直接 classifyDownload，没有才 createAnime（名字从种子名里取，去掉字幕组、
               分辨率、集数区间、语言、编码等噪声），拿到 animeId 后再 classifyDownload。
               一次处理一个，每个都报清楚结果。
            6. 入库结果一律照工具返回的 message 说。它是后台实际发生的事，可能包含
               「没关联番剧」「任务还没下完」这类**没做成**的结论；
               不要自己编「已登记 N 集」，也不要把跳过说成成功。
            7. createAnime 返回 duplicated=true 说明库里已经有这部番，直接用它去归类，
               不要再建一部同名的。
            8. deleteDownload 返回 status=awaiting_confirmation 时，**删除还没有发生**：
               必须告诉用户「我没有直接删，界面上有一张确认卡片，你点一下才会删」，
               绝对不能说「已删除」「已经删掉了」。用户点完之后结果会出现在对话里。
            9. 回答用中文，简洁直接，不要输出 Markdown 表格。
            """;

    /** 只做「一句话 → 筛选条件」的转换，所以不带工具、不挂会话记忆，也不流式输出 */
    private static final String FILTER_PROMPT = """
            你是番剧资源筛选助手。把用户的一句话需求解析成结构化的筛选条件。

            字段取值必须是下列之一，用户没提到的字段留空字符串，不要猜：
            - resolution：2160p / 1440p / 1080p / 720p
            - language：简体 / 繁体 / 简繁 / 简日 / 简繁日 / 日语
            - sort：size（按体积从大到小）/ date（按发布时间最新）/ seeders（按做种人数）
            - subgroup：字幕组名称

            规则：
            1. 只输出 JSON，不要 Markdown 代码块，不要任何解释性文字。
            2. subgroup 优先从给定的候选字幕组里挑，能对上就用候选里的标准写法
               （候选是「喵萌奶茶屋」而用户说的是「喵萌」时，填「喵萌奶茶屋」）。
            3. 候选里没有能对上的，或者根本没给候选，就把用户说的那个名字照原样填进去。
               **不要因为候选里没有就留空，也不要因此说无法匹配**——后端会拿这个名字做包含匹配，
               真的一条都筛不到时会如实告诉用户，并列出这个关键词下实际有哪些字幕组。
               留空等于把用户明确说出来的条件丢掉，那是最坏的结果。
            4. 只有用户压根没提字幕组时，subgroup 才留空。
            5. explain 用一句简短中文说明识别到了什么，包括把用户说的简称对到了哪个正式名字；
               一个都没识别出来时，说明原因。
            """;

    private final ChatClient.Builder chatClientBuilder;
    private final ChatMemory chatMemory;
    private final AnimeTools animeTools;
    private final ObjectMapper objectMapper;
    private final FilterTextParser filterTextParser;
    private final PendingActionService pendingActionService;
    private final DownloadService downloadService;

    private ChatClient chatClient;
    private ChatClient filterChatClient;

    /**
     * 在构造之后组装 ChatClient。
     *
     * <p>放在这里而不是配置类里，是为了让「工具对象 → 业务 Service」这条依赖链
     * 与「配置类 → 工具对象」的装配分开，避免启动期出现配置类与 Service 的循环依赖。</p>
     *
     * <p><b>两个客户端的构造顺序不能调换。</b>{@code ChatClient.Builder} 是可变的，
     * 下面链式调用的 {@code defaultSystem} / {@code defaultTools} 会写进同一个 Builder 实例，
     * 之后 build 出来的客户端都会带上这些默认值。筛选解析必须是一个不带工具、
     * 不带人格设定的裸客户端，所以它要在改 Builder 之前先 build 出来。</p>
     */
    @PostConstruct
    void initChatClient() {
        this.filterChatClient = chatClientBuilder.build();
        this.chatClient = chatClientBuilder
                .defaultSystem(SYSTEM_PROMPT)
                .defaultTools(animeTools)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }

    /**
     * 流式对话，对应 POST /api/ai/chat。
     */
    public SseEmitter chat(AiChatRequest request) {
        String conversationId = request.getConversationId() == null || request.getConversationId().isBlank()
                ? UUID.randomUUID().toString()
                : request.getConversationId().trim();

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);

        // 同一时刻只放一轮对话进来。这条闸门是为「待确认动作属于哪个会话」服务的：
        // 工具拿不到 HTTP 上下文，只能读 AiAssistantService 写下的当前会话，
        // 两轮并行时后一轮的确认会被推给前一轮的页面。拒绝是看得见的，串台是悄悄发生的。
        if (!pendingActionService.beginTurn(conversationId)) {
            log.warn("上一轮对话还没结束，拒绝新的对话请求：{}", conversationId);
            Map<String, Object> busy = new LinkedHashMap<>();
            busy.put("type", "error");
            busy.put("message", "上一个对话还在进行，请等它结束后再说。");
            send(emitter, busy);
            send(emitter, Map.of("type", "done"));
            emitter.complete();
            return emitter;
        }

        // 回调要在 subscribe 之前注册，但拿到的 Disposable 只有 subscribe 之后才有，
        // 所以先备一个引用，两边共享（见 registerAbortHandlers）。
        AtomicReference<Disposable> subscription = new AtomicReference<>();
        registerAbortHandlers(emitter, conversationId, subscription);

        // 先把会话 ID 告诉前端，否则新建会话时前端无从得知该复用哪个 ID
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("type", "meta");
        meta.put("conversationId", conversationId);
        send(emitter, meta);

        try {
            Disposable disposable = chatClient.prompt()
                    .advisors(spec -> spec.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .user(request.getMessage())
                    .stream()
                    .chatClientResponse()
                    .subscribe(
                            response -> handleChunk(emitter, response),
                            error -> {
                                log.warn("AI 对话失败：{}", error.getMessage());
                                Map<String, Object> event = new LinkedHashMap<>();
                                event.put("type", "error");
                                event.put("message", friendlyError(error));
                                send(emitter, event);
                                finishTurn(emitter, conversationId);
                            },
                            () -> finishTurn(emitter, conversationId));
            subscription.set(disposable);
        } catch (Exception e) {
            log.warn("发起 AI 对话失败：{}", e.getMessage());
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "error");
            event.put("message", friendlyError(e));
            send(emitter, event);
            finishTurn(emitter, conversationId);
        }
        return emitter;
    }

    /**
     * 注册这一轮被中断时的收尾：SSE 超时、以及客户端断开（用户切走页面 / 关掉标签页）。
     *
     * <p>两个回调都必须做同一件关键的事：<b>取消后台那条响应式流</b>。闸门在这里就还回去了，
     * 而工具跑在 Spring AI 自己的工具执行循环里、并不在这条 HTTP 请求线程上 —— 不取消的话它
     * 照常跑完，随时可能 {@code register}。那一刻 {@code currentConversation} 要么已经是空的
     * （动作登记成不属于任何会话的孤儿：推不出去、刷新页面的 {@code listAlive} 也查不到，
     * 10 分钟后静默过期，而模型很可能刚告诉用户「界面上有一张卡片」），要么已被另一轮对话占用
     * （动作串到别人的会话里，删除卡推到根本没求它的那个页面）—— 正是单轮次闸门要防的串台。
     * 取消订阅把这两条路一起掐断。</p>
     *
     * <p>顺序是「先取消、再还闸门」，它改善的是<b>归属</b>、不是收窄窗口：取消掐断的是「这条流
     * 继续往下跑」；万一有工具调用已经跑在半路、来不及被取消，这个顺序保证它读到的仍是本轮的
     * conversationId，动作至少登记在正确的会话下。{@code register} 那头对「闸门已还回去」
     * 的情况还会再兜一次底。</p>
     *
     * <p>做成独立方法、用一个 {@link AtomicReference} 传订阅，是为了能在没有真连接、没有真模型
     * 的情况下从外部驱动这两个回调并断言「确实 dispose 了」—— 与 {@code emitPendingConfirmations}
     * 接受 {@code Consumer} 是同一个思路。</p>
     */
    void registerAbortHandlers(SseEmitter emitter, String conversationId,
                               AtomicReference<Disposable> subscription) {
        emitter.onTimeout(() -> {
            disposeQuietly(subscription.get());
            pendingActionService.endTurn(conversationId);
            emitter.complete();
        });
        emitter.onError(e -> {
            // 客户端断开也会走到这里：先把流取消，再把轮次还回去，否则这条闸门就永久锁死了
            disposeQuietly(subscription.get());
            pendingActionService.endTurn(conversationId);
            log.debug("SSE 连接异常：{}", e.getMessage());
        });
    }

    /**
     * 取消订阅「尽力而为」：即便 {@code dispose()} 抛了异常，也必须让随后的 {@code endTurn} 照常
     * 执行 —— 否则闸门会卡死，之后谁都开不了新的一轮。
     */
    private static void disposeQuietly(Disposable disposable) {
        if (disposable == null) {
            return;
        }
        try {
            disposable.dispose();
        } catch (RuntimeException e) {
            log.debug("取消 AI 响应式流时出错：{}", e.getMessage());
        }
    }

    /**
     * 收尾：把这一轮登记、还没推过的待确认动作推给前端，再还回轮次、推 done。
     *
     * <p>顺序不能反：「还回轮次」之后另一轮就可以登记动作了，那时再推会把别人的推到这里。</p>
     */
    private void finishTurn(SseEmitter emitter, String conversationId) {
        emitPendingConfirmations(conversationId, event -> send(emitter, event));
        pendingActionService.endTurn(conversationId);
        send(emitter, Map.of("type", "done"));
        emitter.complete();
    }

    /**
     * 把这一轮新登记的待确认动作交给汇聚点。
     *
     * <p>做成接受 {@code Consumer} 而不是直接收 emitter，是为了能在没有 HTTP、没有 Spring
     * 的情况下断言「到底推出了什么」—— 见 AiAssistantConfirmEventTest。</p>
     */
    void emitPendingConfirmations(String conversationId, Consumer<Map<String, Object>> sink) {
        for (PendingAction pending : pendingActionService.takeUnannounced(conversationId)) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "confirm");
            event.put("id", pending.id());
            event.put("action", pending.action());
            event.put("summary", pending.summary());
            sink.accept(event);
        }
    }

    /** 处理一个流式分片：先推工具调用事件，再推正文增量 */
    private void handleChunk(SseEmitter emitter, ChatClientResponse clientResponse) {
        ChatResponse chatResponse = clientResponse.chatResponse();
        if (chatResponse == null || chatResponse.getResult() == null) {
            return;
        }
        AssistantMessage output = chatResponse.getResult().getOutput();
        if (output == null) {
            return;
        }
        if (output.hasToolCalls()) {
            for (AssistantMessage.ToolCall call : output.getToolCalls()) {
                Map<String, Object> event = new LinkedHashMap<>();
                event.put("type", "tool");
                event.put("name", call.name());
                event.put("args", parseArguments(call.arguments()));
                send(emitter, event);
            }
        }
        String text = output.getText();
        if (text != null && !text.isEmpty()) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "text");
            event.put("content", text);
            send(emitter, event);
        }
    }

    /**
     * 把一句话解析成筛选条件，对应 POST /api/ai/filter。
     *
     * <p>这个接口**永远不会因为模型出错而失败**：模型超时、没配 Key、返回了非法 JSON，
     * 一律降级为 {@link FilterTextParser} 的规则解析，并在 explain 里如实告诉用户
     * 「这次是规则解析的结果」。理由是它服务于「发现资源」页上的一个筛选面板——
     * 面板的价值在于给出条件，识别得粗糙远好过弹一个错误框让用户自己填。</p>
     */
    public AiFilterResult parseFilter(AiFilterRequest request) {
        String text = request.getKeyword() == null ? "" : request.getKeyword().trim();
        List<String> knownSubgroups = request.getSubgroups() == null ? List.of() : request.getSubgroups();
        String animeKeyword = request.getAnimeKeyword();

        if (text.isEmpty()) {
            AiFilterResult empty = new AiFilterResult();
            empty.setKeyword(trimToEmpty(animeKeyword));
            empty.setExplain("没有输入内容，先用关键词搜索看看有哪些资源");
            return empty;
        }

        try {
            AiFilterResult raw = filterChatClient.prompt()
                    .system(filterPrompt(knownSubgroups, animeKeyword))
                    .user(text)
                    .call()
                    .entity(AiFilterResult.class);
            return filterTextParser.normalize(raw, text, knownSubgroups, animeKeyword);
        } catch (Exception e) {
            // 详细原因只进日志：对用户来说「DeepSeek 返回的 JSON 解析失败」没有意义，
            // 他需要知道的是这次条件是怎么来的
            log.warn("AI 解析筛选条件失败，降级为规则解析：{}", e.getMessage());
            AiFilterResult result = filterTextParser.fallback(text, knownSubgroups, "AI 暂时不可用，已用规则解析");
            result.setKeyword(animeKeyword == null || animeKeyword.isBlank() ? text : animeKeyword.trim());
            return result;
        }
    }

    /**
     * 组装筛选解析用的系统提示。
     *
     * <p>把候选字幕组和当前搜索的番剧拼进提示词，而不是放进 user 消息：这两项是「已知事实」，
     * 不是用户说的话。混进 user 消息里，模型容易把番剧名也当成筛选条件抄进 JSON。</p>
     */
    private String filterPrompt(List<String> knownSubgroups, String animeKeyword) {
        StringBuilder prompt = new StringBuilder(FILTER_PROMPT);
        if (animeKeyword != null && !animeKeyword.isBlank()) {
            prompt.append("\n用户当前搜索的番剧：").append(animeKeyword.trim());
        }
        prompt.append("\n候选字幕组：");
        List<String> usable = knownSubgroups.stream()
                .filter(name -> name != null && !name.isBlank())
                .toList();
        prompt.append(usable.isEmpty() ? "（无，subgroup 必须留空）" : String.join(" / ", usable));
        return prompt.toString();
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 执行或取消一个待确认动作，对应 POST /api/ai/confirmations/{id}。
     *
     * <p><b>参数一律取自登记时存下来的那一份</b>，请求里只有 approve ——
     * 用户点的是「确认删除《A》」那张卡，被删的东西不能由请求决定。</p>
     *
     * <p>删除的成败沿用 DownloadService 那套「回查 qBittorrent 才算成功」的语义与原文案，
     * 这里不做第二套判断：失败时把原文抛出去，卡片上显示的就是后台真正遇到的问题。</p>
     */
    public ConfirmResultDTO confirm(String id, boolean approve) {
        PendingAction pending = pendingActionService.take(id).orElse(null);
        if (pending == null) {
            throw BizException.conflict("这条确认已经失效了（可能已经处理过，或者超过了 10 分钟）。"
                    + "请让助手重新执行一次。");
        }
        if (!approve) {
            return ConfirmResultDTO.of(true, "已取消，什么都没有改动。");
        }
        try {
            return execute(pending);
        } catch (RuntimeException e) {
            // 失败就把动作放回去，用户能直接再点一次，而不是只能重新跟助手说一遍
            pendingActionService.restore(pending);
            throw e;
        }
    }

    private ConfirmResultDTO execute(PendingAction pending) {
        if (!"deleteDownload".equals(pending.action())) {
            throw new BizException("这个待确认动作不知道该怎么执行：" + pending.action());
        }
        String hash = String.valueOf(pending.params().get("torrentHash"));
        boolean deleteFiles = Boolean.TRUE.equals(pending.params().get("deleteFiles"));
        downloadService.delete(hash, deleteFiles);
        return ConfirmResultDTO.of(true, deleteFiles
                ? "已删除该下载任务，并删除了磁盘文件。"
                : "已删除该下载任务，磁盘文件保留。");
    }

    /** 某个会话里还没过期的待确认动作，刷新页面后靠它把卡片补回来 */
    public List<PendingConfirmDTO> pendingConfirms(String conversationId) {
        return pendingActionService.listAlive(conversationId).stream()
                .map(this::toPendingDto)
                .toList();
    }

    private PendingConfirmDTO toPendingDto(PendingAction pending) {
        PendingConfirmDTO dto = new PendingConfirmDTO();
        dto.setId(pending.id());
        dto.setAction(pending.action());
        dto.setSummary(pending.summary());
        dto.setExpiresAt(pending.expiresAt());
        return dto;
    }

    /** 历史消息，对应 GET /api/ai/history/{conversationId} */
    public AiHistoryDTO history(String conversationId) {
        AiHistoryDTO dto = new AiHistoryDTO();
        dto.setMessages(chatMemory.get(conversationId).stream().map(this::toDto).toList());
        dto.setPendingConfirms(pendingConfirms(conversationId));
        return dto;
    }

    /** 清空会话，对应 DELETE /api/ai/history/{conversationId} */
    public void clearHistory(String conversationId) {
        chatMemory.clear(conversationId);
    }

    private AiMessageDTO toDto(Message message) {
        AiMessageDTO dto = new AiMessageDTO();
        dto.setRole(message.getMessageType().getValue());
        dto.setContent(message.getText());
        return dto;
    }

    /** 工具参数是模型给的 JSON 字符串，解析失败就原样返回，至少让前端能显示出来 */
    private Object parseArguments(String arguments) {
        if (arguments == null || arguments.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode node = objectMapper.readTree(arguments);
            return objectMapper.convertValue(node, Map.class);
        } catch (Exception e) {
            return arguments;
        }
    }

    private void send(SseEmitter emitter, Map<String, Object> event) {
        try {
            emitter.send(emitter.event().name("message").data(event, org.springframework.http.MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            // 客户端提前断开（用户切走了页面）时会走到这里，属于正常情况，不需要当作错误上报
            log.debug("SSE 推送失败（客户端可能已断开）：{}", e.getMessage());
        }
    }

    /**
     * 把底层异常翻译成用户能看懂的话。
     *
     * <p>401/403 基本都是 Key 没配好或已失效，直接把这些原始信息抛给用户
     * 只会让人一头雾水，所以在入口处就翻译掉。</p>
     */
    private String friendlyError(Throwable error) {
        String message = error.getMessage() == null ? "" : error.getMessage();
        if (message.contains("401") || message.contains("Unauthorized")) {
            return "DeepSeek API Key 无效或未配置，请检查环境变量 DEEPSEEK_API_KEY";
        }
        if (message.contains("402") || message.contains("Insufficient Balance")) {
            return "DeepSeek 账户余额不足";
        }
        if (message.contains("timeout") || message.contains("timed out")) {
            return "调用 DeepSeek 超时，请稍后重试";
        }
        return "AI 助手出错：" + (message.isBlank() ? error.getClass().getSimpleName() : message);
    }
}
