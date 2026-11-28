/**
 * 认证模块
 * <p>
 * 只做一件事：把 HTTP 请求里的 {@code Authorization: Bearer} 变成 {@link com.example.miniaagent.auth.UserPrincipal}，
 * 并在请求结束时清理，避免线程复用导致身份串号。
 * <p>
 * 明确不负责的部分：
 * <ul>
 *   <li>不判断「这个 Agent / 会话 / 轨迹是不是你的」——那是业务归属，属于各模块的服务层</li>
 *   <li>不做角色权限矩阵——当前只有 ADMIN / USER 两档，用 {@link com.example.miniaagent.auth.UserContext#isAdmin()} 判断即可</li>
 *   <li>不做令牌吊销——无状态 JWT 没有「服务端退出」，需要时另加黑名单</li>
 * </ul>
 */
package com.example.miniaagent.auth;
