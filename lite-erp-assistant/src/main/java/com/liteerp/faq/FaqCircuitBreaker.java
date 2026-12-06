package com.liteerp.faq;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 远程调用熔断：连续失败后一段时间不再发请求，直接把用户引到本地话术。
 *
 * <p>为什么必须有：平台挂了、网络断了、凭据过期了，这三种情况的共同点是"重试也不会好"。
 * 没有熔断时，每一次用户提问都要白等超时（默认 8 秒 × 重试 2 次），页面上就是一个转圈，
 * 用户以为系统坏了。熔断打开后，请求立即返回本地兜底话术，恢复后自动放一个探测请求过去。</p>
 *
 * <p>状态机很小：CLOSED（正常） → 连续失败 3 次 → OPEN（拒绝远程请求，持续 30 秒）
 * → 半开（放一个请求试探） → 成功回 CLOSED，失败重回 OPEN。按租户隔离，
 * 一家客户的凭据失效不影响其他客户。</p>
 */
@Component
public class FaqCircuitBreaker {

    /** 熔断状态。 */
    public enum State {
        CLOSED, OPEN, HALF_OPEN
    }

    static final int FAILURE_THRESHOLD = 3;
    static final long OPEN_MILLIS = 30_000L;

    private final Map<Long, Counter> counters = new ConcurrentHashMap<>();

    /** 是否允许发起远程请求；半开状态下只放一个（这个请求自己就是探测）。 */
    public boolean allow(long tenantId, long now) {
        Counter counter = counters.get(tenantId);
        if (counter == null) {
            return true;
        }
        synchronized (counter) {
            if (counter.openUntil == 0) {
                return true;
            }
            if (now < counter.openUntil) {
                return false;
            }
            // 到点了，放一个探测请求过去
            counter.probing = true;
            return true;
        }
    }

    /** 远程成功：清零并关闭熔断。 */
    public void onSuccess(long tenantId) {
        Counter counter = counters.get(tenantId);
        if (counter == null) {
            return;
        }
        synchronized (counter) {
            counter.failures.set(0);
            counter.openUntil = 0;
            counter.probing = false;
        }
    }

    /** 远程失败：累计到阈值就打开。 */
    public void onFailure(long tenantId, long now) {
        Counter counter = counters.computeIfAbsent(tenantId, k -> new Counter());
        synchronized (counter) {
            int failures = counter.failures.incrementAndGet();
            if (counter.probing || failures >= FAILURE_THRESHOLD) {
                counter.openUntil = now + OPEN_MILLIS;
                counter.probing = false;
            }
        }
    }

    /** 对外展示的状态；已过期的 OPEN 视为半开，便于运维理解"正在试探恢复"。 */
    public State state(long tenantId, long now) {
        Counter counter = counters.get(tenantId);
        if (counter == null) {
            return State.CLOSED;
        }
        synchronized (counter) {
            if (counter.openUntil == 0) {
                return State.CLOSED;
            }
            return now < counter.openUntil ? State.OPEN : State.HALF_OPEN;
        }
    }

    /** 连续失败次数，状态接口展示用。 */
    public int failures(long tenantId) {
        Counter counter = counters.get(tenantId);
        return counter == null ? 0 : counter.failures.get();
    }

    public void reset() {
        counters.clear();
    }

    private static final class Counter {
        private final AtomicInteger failures = new AtomicInteger();
        private long openUntil;
        private boolean probing;
    }
}