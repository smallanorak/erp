package com.liteerp.faq;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 每人每分钟的远程问答限流。
 *
 * <p>为什么限在"人"而不是"租户"：平台额度是按应用（租户）算的，但真要超额，
 * 通常是某个用户拿助手当搜索框连刷。按人限流既能保住整体额度，又不会因为一个人
 * 影响别人正常提问。</p>
 *
 * <p>算法是滑动窗口（记录最近一分钟每次被放行的时间戳），比固定窗口准确，
 * 单机内存占用也很小（一条记录一个 long）。限流只作用于远程调用：本地话术和缓存命中
 * 不消耗额度，被限流的用户仍然能拿到"要不要试试这些常见问题"的引导。</p>
 */
@Component
public class FaqRateLimiter {

    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    /**
     * 申请一次远程调用额度。
     *
     * @param limitPerMinute 每分钟上限，<=0 表示不限
     * @return true 放行，false 超限
     */
    public boolean tryAcquire(long tenantId, long userId, int limitPerMinute) {
        if (limitPerMinute <= 0) {
            return true;
        }
        String key = tenantId + ":" + userId;
        long now = System.currentTimeMillis();
        long floor = now - 60_000L;
        Deque<Long> window = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && window.peekFirst() < floor) {
                window.pollFirst();
            }
            if (window.size() >= limitPerMinute) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    /** 当前正在跟踪的用户数，便于排查内存是否异常增长。 */
    public int trackedKeys() {
        return windows.size();
    }

    /** 清空（测试或改配置后调用）。 */
    public void clear() {
        windows.clear();
    }
}