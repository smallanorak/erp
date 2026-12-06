package com.liteerp.faq;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 限流与熔断：额度、隔离、状态机恢复。 */
class FaqResilienceTest {

    @Test
    void 每分钟额度用完后不再放行() {
        FaqRateLimiter limiter = new FaqRateLimiter();

        assertTrue(limiter.tryAcquire(1L, 100L, 2));
        assertTrue(limiter.tryAcquire(1L, 100L, 2));
        assertFalse(limiter.tryAcquire(1L, 100L, 2));
    }

    @Test
    void 额度按人隔离() {
        FaqRateLimiter limiter = new FaqRateLimiter();

        assertTrue(limiter.tryAcquire(1L, 100L, 1));
        assertFalse(limiter.tryAcquire(1L, 100L, 1));
        // 换个用户不受影响
        assertTrue(limiter.tryAcquire(1L, 101L, 1));
    }

    @Test
    void 额度为零表示不限() {
        FaqRateLimiter limiter = new FaqRateLimiter();
        for (int i = 0; i < 50; i++) {
            assertTrue(limiter.tryAcquire(1L, 100L, 0));
        }
    }

    @Test
    void 连续失败三次熔断打开_半开后再失败继续熔断() {
        FaqCircuitBreaker breaker = new FaqCircuitBreaker();
        long now = 1_000_000L;

        assertTrue(breaker.allow(1L, now));
        breaker.onFailure(1L, now);
        breaker.onFailure(1L, now);
        assertEquals(FaqCircuitBreaker.State.CLOSED, breaker.state(1L, now));
        breaker.onFailure(1L, now);

        assertEquals(FaqCircuitBreaker.State.OPEN, breaker.state(1L, now));
        assertFalse(breaker.allow(1L, now + 1_000L));

        // 30 秒后进入半开，放一个探测请求
        long halfOpenAt = now + FaqCircuitBreaker.OPEN_MILLIS + 1;
        assertEquals(FaqCircuitBreaker.State.HALF_OPEN, breaker.state(1L, halfOpenAt));
        assertTrue(breaker.allow(1L, halfOpenAt));
        breaker.onFailure(1L, halfOpenAt);
        assertFalse(breaker.allow(1L, halfOpenAt + 1));
    }

    @Test
    void 半开探测成功即恢复() {
        FaqCircuitBreaker breaker = new FaqCircuitBreaker();
        long now = 1_000_000L;
        for (int i = 0; i < 3; i++) {
            breaker.onFailure(1L, now);
        }
        long halfOpenAt = now + FaqCircuitBreaker.OPEN_MILLIS + 1;
        assertTrue(breaker.allow(1L, halfOpenAt));
        breaker.onSuccess(1L);

        assertEquals(FaqCircuitBreaker.State.CLOSED, breaker.state(1L, halfOpenAt));
        assertEquals(0, breaker.failures(1L));
        assertTrue(breaker.allow(1L, halfOpenAt));
    }

    @Test
    void 熔断按租户隔离() {
        FaqCircuitBreaker breaker = new FaqCircuitBreaker();
        long now = 1_000_000L;
        for (int i = 0; i < 3; i++) {
            breaker.onFailure(1L, now);
        }
        assertFalse(breaker.allow(1L, now));
        assertTrue(breaker.allow(2L, now));
    }
}