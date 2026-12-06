package com.liteerp.faq;

import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 答案缓存：同一租户、同一个问法短时间内只打一次远程。
 *
 * <p>为什么值得做：用户会反复问同一句（"采购订单在哪儿"），刷新页面、换个人问也都是同一句。
 * 远程一次要几百毫秒到几秒、还要占平台额度；本地命中是微秒级。</p>
 *
 * <p>边界：key 带租户，避免 A 公司的答案被 B 公司看到；只缓存"正常答案"，
 * 降级话术和拒答不进缓存——降级是临时状态，缓存住会让平台恢复后还在说"连不上"。</p>
 */
@Component
public class FaqAnswerCache {

    /** 单条缓存项。 */
    public record CachedAnswer(String answer, String suggestion, long expireAt) {}

    private static final int MAX_ENTRIES = 1000;

    /** 访问顺序的 LinkedHashMap + removeEldestEntry 就是最朴素的 LRU，不必引入 Caffeine。 */
    private final Map<String, CachedAnswer> entries = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CachedAnswer> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    /** 取缓存；过期或不存在返回 null。 */
    public synchronized CachedAnswer get(long tenantId, String question, long now) {
        String key = key(tenantId, question);
        CachedAnswer cached = entries.get(key);
        if (cached == null) {
            return null;
        }
        if (cached.expireAt() <= now) {
            entries.remove(key);
            return null;
        }
        return cached;
    }

    /** 写缓存；ttlSeconds 为 0 时直接跳过。 */
    public synchronized void put(long tenantId, String question, String answer, String suggestion,
                                 int ttlSeconds, long now) {
        if (ttlSeconds <= 0 || answer == null || answer.isBlank()) {
            return;
        }
        entries.put(key(tenantId, question), new CachedAnswer(answer, suggestion, now + ttlSeconds * 1000L));
    }

    /** 当前缓存条数（状态接口展示用）。 */
    public synchronized int size() {
        return entries.size();
    }

    /** 清空某个租户的缓存（改配置、改话术时调用）。 */
    public synchronized void evict(long tenantId) {
        String prefix = tenantId + "|";
        Iterator<String> iterator = entries.keySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().startsWith(prefix)) {
                iterator.remove();
            }
        }
    }

    public synchronized void clear() {
        entries.clear();
    }

    /** 问法归一化后作为 key：空格、标点、大小写的差异不该各占一条缓存。 */
    static String key(long tenantId, String question) {
        String text = question == null ? "" : question;
        // 先去掉标点（"库存怎么查？"和"库存怎么查"是同一个问题），再统一大小写与分隔符
        return tenantId + "|" + FaqGuard.normalize(FaqGuard.stripNoise(text));
    }
}