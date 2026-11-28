package com.example.miniaagent.support;

import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.auth.UserPrincipal;
import com.example.miniaagent.user.domain.UserRole;

/**
 * 测试用登录态
 * <p>
 * Controller 现在从 {@link UserContext} 取当前用户，standalone MockMvc 不会经过拦截器，
 * 因此每个测试都要显式「登录」。抽一个常量类，避免各测试各写一套 ID 导致断言对不上。
 * <p>
 * 用法：
 * <pre>
 * &#64;BeforeEach void login() { TestUsers.loginAsAlice(); }
 * &#64;AfterEach  void logout() { TestUsers.logout(); }
 * </pre>
 */
public final class TestUsers {

    /**
     * 普通用户，ID 固定为 1（与多数既有测试断言中的 agentId=1 区分开，避免混淆）
     */
    public static final UserPrincipal ALICE = new UserPrincipal(1L, "alice", "Alice", UserRole.USER);

    /**
     * 另一个普通用户，用于隔离测试
     */
    public static final UserPrincipal BOB = new UserPrincipal(2L, "bob", "Bob", UserRole.USER);

    /**
     * 管理员
     */
    public static final UserPrincipal ADMIN = new UserPrincipal(99L, "admin", "管理员", UserRole.ADMIN);

    private TestUsers() {
    }

    /**
     * 绑定当前线程的登录用户
     *
     * @param principal 身份
     */
    public static void loginAs(UserPrincipal principal) {
        UserContext.set(principal);
    }

    /**
     * 绑定普通用户 alice
     */
    public static void loginAsAlice() {
        loginAs(ALICE);
    }

    /**
     * 清理登录态
     */
    public static void logout() {
        UserContext.clear();
    }
}
