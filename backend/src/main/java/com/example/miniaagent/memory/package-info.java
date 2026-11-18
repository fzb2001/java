/**
 * Memory（记忆）模块
 * <p>
 * 会话与消息的持久化、最近 N 轮窗口的加载与落库节点（MemoryLoadNode / MemoryPersistNode），
 * 以及历史消息查询接口。窗口只截断、不摘要。
 */
package com.example.miniaagent.memory;