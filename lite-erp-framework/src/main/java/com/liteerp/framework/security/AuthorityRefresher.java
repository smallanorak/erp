package com.liteerp.framework.security;

import java.util.List;

/**
 * 权限刷新出口。
 *
 * <p>JWT 里带着登录那一刻的权限码，管理员在后台改了角色权限、或者发了版本升级补了新的
 * 权限码，当事人手里的旧 token 仍是旧集合，于是出现"我明明给了权限他还是 403"。
 * 这里留一个窄接口给上层实现（system 模块），过滤器按 userId 重新取一次。</p>
 *
 * <p>放在 framework 而不是直接依赖 system，是为了保持依赖方向：framework 不认业务模块。</p>
 */
public interface AuthorityRefresher {

    /**
     * 按账号重新加载角色与权限。
     *
     * @return 账号不存在或已停用时返回 null
     */
    Result load(Long tenantId, Long userId);

    record Result(List<String> roles, List<String> permissions) {
    }
}