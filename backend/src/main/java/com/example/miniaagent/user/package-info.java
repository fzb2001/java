/**
 * 用户模块
 * <p>
 * 职责：账号的创建、认证与资料维护。
 * <p>
 * 分层与其他模块一致：domain（实体 + 仓储接口）/ infrastructure（MyBatis 实现）/
 * service（业务规则）/ api（DTO / VO / Controller）。
 * <p>
 * 与 auth 包的分工：本包不关心「令牌怎么签发」，只知道如何在数据库里存一个能校验的密码；
 * auth 包不关心「用户怎么注册」，只负责把 userId 变成令牌、再从令牌还原出身份。
 */
package com.example.miniaagent.user;
