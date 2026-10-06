package com.smartanime.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 待确认动作表 + 单轮次闸门。
 *
 * <p><b>为什么放在进程内存里</b>：本机单人使用。重启后待确认动作消失是正确行为 ——
 * 那些动作本来就还没发生，用户重新说一句让助手再做一次即可。落库反而会在重启后
 * 摆出一堆「上一世的」删除请求，还多一张要维护的表。</p>
 *
 * <p><b>为什么需要一个「当前轮次」标记</b>：工具跑在 Spring AI 内部的工具执行循环里，
 * 手里没有 HTTP 上下文，拿不到当前对话属于哪个会话；而 {@code chat()}` 在 Tomcat 线程上、
 * 工具在响应式链上，ThreadLocal 也传不过去（见规格 4.7 那一节的取舍）。
 * 所以只能由 {@code AiAssistantService} 在开一轮时把会话写进来 ——
 * 「同一时刻只允许一轮对话」这条约束就是为它服务的：没有它，两个标签页同时说话时
 * A 的删除请求会被推给 B。</p>
 */
@Slf4j
@Component
public class PendingActionService {

    /**
     * 没过期时间。测试会把它改成负数来造一个「刚登记就过期」的动作 ——
     * 等 10 分钟不是测试该干的事，而多一个构造函数会让 Spring 找不到该用哪个
     * （见 BeanConstructorWiringTest 守的那件事）。
     */
    Duration ttl = Duration.ofMinutes(10);

    private final Map<String, PendingAction> actions = new ConcurrentHashMap<>();
    /** 已经推给前端的动作：只影响「要不要再推一次」，不影响它还能不能被执行 */
    private final Set<String> announced = ConcurrentHashMap.newKeySet();
    private final AtomicReference<String> currentConversation = new AtomicReference<>();

    /** 开一轮对话；已经有一轮在跑时返回 false，调用方据此拒绝这次请求 */
    public boolean beginTurn(String conversationId) {
        return currentConversation.compareAndSet(null, conversationId);
    }

    /**
     * 结束一轮。正常完成、超时、客户端断开三条路上各会调一次，所以必须幂等：
     * 只有这一轮还持有闸门时才释放，第二次调用（这一轮早已过期）不会误伤别人。
     *
     * <p>校验持有者是为了堵住「串台」：A 轮客户端断开后 B 轮进场，A 的响应式流
     * 并没有被取消、照常走完收尾，若无条件清空就会把 B 的闸门一起抹掉。</p>
     */
    public void endTurn(String conversationId) {
        if (!currentConversation.compareAndSet(conversationId, null)) {
            log.warn("结束对话轮次时该会话已不持有闸门，跳过释放：{}", conversationId);
        }
    }

    /**
     * 登记一个待确认动作。会话取自当前轮次。
     *
     * <p>没有轮次在跑时 <b>返回 {@code null}，而不是登记一个不属于任何会话的动作</b>。
     * 孤儿动作推不出去、刷新页面的 {@code listAlive} 也查不到，会在 10 分钟后静默过期 ——
     * 而模型拿到的若是 {@code status=awaiting_confirmation}，它就会照着系统提示词告诉用户
     * 「界面上有一张确认卡片」，那张卡片却永远不会出现。这条路径是可到达的：客户端断开时
     * {@code onError} 已经把闸门还了回去，而工具跑在一条与 HTTP 请求无关的响应式链上，
     * 取消订阅后这个窗口极窄，但并非为零。所以宁可让调用方拿到 null 去如实回话，也不造孤儿。</p>
     */
    public PendingAction register(String action, Map<String, Object> params, String summary) {
        long now = System.currentTimeMillis();
        purgeExpired(now);
        String conversationId = currentConversation.get();
        if (conversationId == null) {
            log.warn("没有进行中的对话轮次，拒绝登记待确认动作（不属于任何会话）：{}", action);
            return null;
        }
        PendingAction pending = new PendingAction(
                UUID.randomUUID().toString(), conversationId, action,
                Map.copyOf(params), summary, now + ttl.toMillis());
        actions.put(pending.id(), pending);
        return pending;
    }

    /**
     * 这一轮新登记、还没推给前端的动作；调用后标记成已推，下一轮不会重复推。
     *
     * <p>已推的动作仍然留在 {@link #listAlive} 里 —— 刷新页面之后卡片要靠它补回来。</p>
     */
    public List<PendingAction> takeUnannounced(String conversationId) {
        long now = System.currentTimeMillis();
        purgeExpired(now);
        List<PendingAction> fresh = new ArrayList<>();
        for (PendingAction pending : actions.values()) {
            if (!pending.conversationId().equals(conversationId)) {
                continue;
            }
            if (announced.add(pending.id())) {
                fresh.add(pending);
            }
        }
        fresh.sort(Comparator.comparingLong(PendingAction::expiresAt));
        return fresh;
    }

    /** 取出并立刻移除：同一条确认只能用一次 */
    public Optional<PendingAction> take(String id) {
        if (id == null) {
            return Optional.empty();
        }
        PendingAction pending = actions.remove(id);
        if (pending == null) {
            return Optional.empty();
        }
        announced.remove(id);
        if (pending.expiresAt() < System.currentTimeMillis()) {
            log.info("待确认动作已过期，丢弃：{} {}", pending.action(), pending.id());
            return Optional.empty();
        }
        return Optional.of(pending);
    }

    /**
     * 执行失败时把它放回去，让用户能直接再点一次。
     *
     * <p>不放回去的话，「qBittorrent 连不上」这种失败会把卡片变成一句「已失效，请让助手重做」——
     * 而用户的本意只是重试一下。成功执行过的动作不会再回到这里（take 已经把它移除了）。</p>
     */
    public void restore(PendingAction pending) {
        if (pending != null) {
            actions.put(pending.id(), pending);
        }
    }

    /** 用户点了取消 */
    public void discard(String id) {
        if (id != null) {
            actions.remove(id);
            announced.remove(id);
        }
    }

    /** 某个会话里还没过期的动作，供刷新页面后把卡片补回来。按登记先后排列 */
    public List<PendingAction> listAlive(String conversationId) {
        long now = System.currentTimeMillis();
        purgeExpired(now);
        List<PendingAction> alive = new ArrayList<>();
        for (PendingAction pending : actions.values()) {
            if (pending.conversationId().equals(conversationId) && pending.expiresAt() >= now) {
                alive.add(pending);
            }
        }
        // TTL 是固定的，所以按过期时间排就是按登记先后排
        alive.sort(Comparator.comparingLong(PendingAction::expiresAt));
        return alive;
    }

    private void purgeExpired(long now) {
        actions.values().removeIf(pending -> {
            if (pending.expiresAt() < now) {
                announced.remove(pending.id());
                return true;
            }
            return false;
        });
    }
}
