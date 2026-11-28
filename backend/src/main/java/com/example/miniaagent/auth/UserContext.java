package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;

/**
 * 当前请求的登录用户
 * <p>
 * 用 ThreadLocal 而不是把 principal 一路当参数传：业务方法签名会因此全部长出
 * 一个 {@code userId} 形参，而绝大多数调用方并不关心它。
 * <p>
 * 生命周期严格由 {@link AuthInterceptor} 控制：
 * <ul>
 *   <li>preHandle 解析令牌后 {@link #set(UserPrincipal)}</li>
 *   <li>afterCompletion 无条件 {@link #clear()}，避免线程池复用导致身份串号</li>
 * </ul>
 * 这里不清除的后果比想象中严重：Tomcat 线程会被下一个请求复用，
 * 上一个用户的身份会「继承」给下一个请求，等于越权。
 */
public final class UserContext {

    private static final ThreadLocal<UserPrincipal> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    /**
     * 绑定当前线程的登录用户
     *
     * @param principal 身份
     */
    public static void set(UserPrincipal principal) {
        HOLDER.set(principal);
    }

    /**
     * 获取当前登录用户（可能为空，用于测试或可选场景）
     *
     * @return 身份，未登录时为 null
     */
    public static UserPrincipal current() {
        return HOLDER.get();
    }

    /**
     * 获取当前登录用户，未登录直接 401
     *
     * @return 身份
     */
    public static UserPrincipal require() {
        UserPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BusinessException(401, "未登录或登录已过期");
        }
        return principal;
    }

    /**
     * 当前用户 ID 的字符串形式
     * <p>
     * 会话与轨迹的 {@code user_id} 列是 VARCHAR，统一在这里转，
     * 避免各处出现 {@code String.valueOf(id)} 与 {@code id.toString()} 两种写法。
     *
     * @return 用户 ID 字符串
     */
    public static String requireUserId() {
        return String.valueOf(require().id());
    }

    /**
     * 当前用户是否管理员
     *
     * @return 未登录时为 false
     */
    public static boolean isAdmin() {
        UserPrincipal principal = HOLDER.get();
        return principal != null && principal.isAdmin();
    }

    /**
     * 清理绑定（由拦截器在请求结束时调用）
     */
    public static void clear() {
        HOLDER.remove();
    }
}
