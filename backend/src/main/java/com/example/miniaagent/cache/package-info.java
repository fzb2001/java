/**
 * Redis 缓存
 * <p>
 * 两类用途，边界不同：
 * <ul>
 *   <li><b>数据缓存</b>（会话消息、Agent 元数据）：cache-aside，未命中回源数据库，
 *       写入时主动失效。缓存内容过期最多让用户看到旧数据，不影响正确性以外的行为</li>
 *   <li><b>鉴权状态</b>（令牌吊销、登录失败计数）：Redis 是这些状态的唯一存储，
 *       不可用时按「无吊销记录 / 无失败记录」放行，宁可短暂削弱防护也不锁死全站</li>
 * </ul>
 * 本包只提供通用的键值能力（{@link com.example.miniaagent.cache.RedisCache}）与键约定，
 * 不知道任何业务实体——序列化什么、什么时候失效，由各模块自己决定。
 */
package com.example.miniaagent.cache;
