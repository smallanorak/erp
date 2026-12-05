package com.liteerp.system.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败计数与临时锁定。
 *
 * <p>此前登录接口没有任何节流：一个脚本可以无限次试密码。这里做最小可用版本——
 * 同一账号连续失败 5 次锁 10 分钟，成功即清零。用内存计数而不是落库，
 * 是因为它只在单实例内有意义；将来上多实例时应换成 Redis（见 ADR-024）。</p>
 *
 * <p>注意：按账号加锁意味着别人可以故意输错来锁住某个账号（DoS）。对内部系统
 * 来说这个风险小于暴力破解，故接受；公开 SaaS 场景应改为"账号 + IP"双维度。</p>
 */
@Slf4j
@Component
public class LoginAttemptService {

    static final int MAX_FAILS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(10);

    private final Map<String, State> states = new ConcurrentHashMap<>();

    /** 返回剩余锁定秒数，0 表示未锁定 */
    public long lockedSeconds(String username) {
        State state = states.get(key(username));
        if (state == null || state.lockedUntil == null) {
            return 0;
        }
        long left = Duration.between(Instant.now(), state.lockedUntil).getSeconds();
        if (left <= 0) {
            states.remove(key(username));
            return 0;
        }
        return left;
    }

    public synchronized void onFailure(String username) {
        State state = states.computeIfAbsent(key(username), k -> new State());
        state.fails++;
        if (state.fails >= MAX_FAILS) {
            state.lockedUntil = Instant.now().plus(LOCK_DURATION);
            state.fails = 0;
            log.warn("账号 {} 连续登录失败 {} 次，锁定 {} 分钟", username, MAX_FAILS, LOCK_DURATION.toMinutes());
        }
    }

    public void onSuccess(String username) {
        states.remove(key(username));
    }

    private String key(String username) {
        return username == null ? "" : username.trim().toLowerCase();
    }

    private static class State {
        int fails;
        Instant lockedUntil;
    }
}