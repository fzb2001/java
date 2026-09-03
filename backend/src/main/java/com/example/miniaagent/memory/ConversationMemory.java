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
     * 获取指定会话
     *
     * @param conversationId 会话 ID
     * @return 会话；不存在时返回 null
     */
    Conversation getConversation(String conversationId);

    /**
     * 列出全部会话（按更新时间倒序），供前端历史列表展示
     *
     * @return 会话列表
     */
    List<Conversation> listConversations();

    /**
     * 查询指定会话在 afterId 之后新增的消息（按 id 正序）
     * <p>
     * 用于增量 Summary：只读取上一次 Summary 之后新增的消息，禁止读取全部历史。
     *
     * @param conversationId 会话 ID
     * @param afterId        起始消息 ID（不含），为空则返回全部
     * @return 消息列表
     */
    List<Message> getMessagesAfter(String conversationId, Long afterId);

    /**
     * 统计指定会话在 afterId 之后的消息数量
     *
     * @param conversationId 会话 ID
     * @param afterId        起始消息 ID（不含），为空则统计全部
     * @return 消息数量
     */
    long countMessagesAfter(String conversationId, Long afterId);

    /**
     * 获取指定会话最近 limit 条消息（时间正序）
     * <p>
     * 数据库直接 LIMIT 限制数量，不允许查询全部历史后再由 Java 过滤。
     *
     * @param conversationId 会话 ID
     * @param limit          最大条数
     * @return 最近 limit 条消息，时间正序
     */
    List<Message> getRecentMessages(String conversationId, int limit);

    /**
     * 重命名会话
     *
     * @param conversationId 会话 ID
     * @param title          新标题
     */
    void rename(String conversationId, String title);

    /**
     * 更新会话摘要（summary）与摘要断点（summaryMessageId）
     * <p>
     * 只更新非空字段（MyBatis-Plus 默认忽略 null）。
     *
     * @param conversationId    会话 ID
     * @param summary           摘要内容（为空则不改）
     * @param summaryMessageId  摘要已覆盖的最后一条消息 ID（为空则不改）
     */
    void updateSummary(String conversationId, String summary, Long summaryMessageId);

    /**
     * 清空指定会话（含消息与会话记录）
     *
     * @param conversationId 会话 ID
     */
    void clear(String conversationId);
}
