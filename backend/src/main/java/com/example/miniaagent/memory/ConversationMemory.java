package com.example.miniaagent.memory;

import java.util.List;

/**
 * 会话记忆接口（V2）
 * <p>
 * Memory 只关心"保存消息 / 查询消息 / 创建会话 / 清空会话"，不关心底层存储。
 * 当前实现基于 MySQL（DatabaseConversationMemory），未来可替换为 Redis 等实现，
 * 上层（Controller）无需改动。
 */
public interface ConversationMemory {

    /**
     * 追加一条用户消息
     *
     * @param conversationId 会话 ID
     * @param content        消息内容
     */
    void addUserMessage(String conversationId, String content);

    /**
     * 追加一条助手消息
     *
     * @param conversationId 会话 ID
     * @param content        消息内容
     */
    void addAssistantMessage(String conversationId, String content);

    /**
     * 获取指定会话的完整消息列表（按时间顺序）
     *
     * @param conversationId 会话 ID
     * @return 消息列表
     */
    List<Message> getMessages(String conversationId);

    /**
     * 列出全部会话（按更新时间倒序），供前端历史列表展示
     *
     * @return 会话列表
     */
    List<Conversation> listConversations();

    /**
     * 重命名会话
     *
     * @param conversationId 会话 ID
     * @param title          新标题
     */
    void rename(String conversationId, String title);

    /**
     * 清空指定会话（含消息与会话记录）
     *
     * @param conversationId 会话 ID
     */
    void clear(String conversationId);
}
