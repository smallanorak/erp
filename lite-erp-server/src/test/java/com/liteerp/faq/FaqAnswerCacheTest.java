package com.liteerp.faq;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 答案缓存：命中、过期、租户隔离、LRU 上限。 */
class FaqAnswerCacheTest {

    @Test
    void 写入后能读到_到期即失效() {
        FaqAnswerCache cache = new FaqAnswerCache();
        long now = 1_000_000L;
        cache.put(1L, "库存怎么查", "去库存余额", null, 60, now);

        assertNotNull(cache.get(1L, "库存怎么查", now + 59_000L));
        assertNull(cache.get(1L, "库存怎么查", now + 60_000L));
    }

    @Test
    void 问法归一化_空格标点不影响命中() {
        FaqAnswerCache cache = new FaqAnswerCache();
        long now = 1_000_000L;
        cache.put(1L, "库存 怎么查？", "去库存余额", null, 60, now);

        assertNotNull(cache.get(1L, "库存怎么查", now + 1));
    }

    @Test
    void 不同租户互不可见() {
        FaqAnswerCache cache = new FaqAnswerCache();
        long now = 1_000_000L;
        cache.put(1L, "库存怎么查", "租户1的答案", null, 60, now);

        assertNull(cache.get(2L, "库存怎么查", now + 1));
    }

    @Test
    void TTL为零时不缓存() {
        FaqAnswerCache cache = new FaqAnswerCache();
        long now = 1_000_000L;
        cache.put(1L, "库存怎么查", "答案", null, 0, now);

        assertNull(cache.get(1L, "库存怎么查", now));
        assertEquals(0, cache.size());
    }

    @Test
    void 清空单租户不影响其他租户() {
        FaqAnswerCache cache = new FaqAnswerCache();
        long now = 1_000_000L;
        cache.put(1L, "问一", "答一", null, 60, now);
        cache.put(2L, "问一", "答二", null, 60, now);

        cache.evict(1L);

        assertNull(cache.get(1L, "问一", now + 1));
        assertNotNull(cache.get(2L, "问一", now + 1));
    }

    @Test
    void 超过上限淘汰最久未用的() {
        FaqAnswerCache cache = new FaqAnswerCache();
        long now = 1_000_000L;
        // 上限 1000：写 1001 条，最早那条应被淘汰
        for (int i = 0; i < 1001; i++) {
            cache.put(1L, "问题" + i, "答案" + i, null, 600, now);
        }
        assertTrue(cache.size() <= 1000);
        assertNull(cache.get(1L, "问题0", now + 1));
        assertNotNull(cache.get(1L, "问题1000", now + 1));
    }
}