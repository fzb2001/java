package com.example.miniaagent.memory.api.controller;

import com.example.miniaagent.common.response.R;
import com.example.miniaagent.memory.Conversation;
import com.example.miniaagent.memory.ConversationMemory;
import com.example.miniaagent.memory.Message;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 会话记忆控制器（V2）
 * <p>
 * 提供对话记录的查询 / 删除 / 重命名接口，数据来自 MySQL（fzb001）。
 * 前端历史对话列表与消息展示均由此接口驱动。
 */
@Slf4j
@RestController
@RequestMapping("/api/memory")
@RequiredArgsConstructor
public class MemoryController {

    private final ConversationMemory memory;

    /**
     * 查询全部会话（按更新时间倒序）
     *
     * @return 会话列表
     */
    @GetMapping("/conversations")
    public R<List<Conversation>> conversations() {
        return R.success(memory.listConversations());
    }

    /**
     * 查询指定会话的消息列表
     *
     * @param conversationId 会话 ID
     * @return 消息列表
     */
    @GetMapping("/conversations/{conversationId}/messages")
    public R<List<Message>> messages(@PathVariable String conversationId) {
        return R.success(memory.getMessages(conversationId));
    }

    /**
     * 删除会话（含消息）
     *
     * @param conversationId 会话 ID
     * @return 空响应
     */
    @DeleteMapping("/conversations/{conversationId}")
    public R<Void> delete(@PathVariable String conversationId) {
        memory.clear(conversationId);
        return R.success();
    }

    /**
     * 重命名会话
     *
     * @param conversationId 会话 ID
     * @param body           { "title": "新标题" }
     * @return 空响应
     */
    @PutMapping("/conversations/{conversationId}/title")
    public R<Void> rename(@PathVariable String conversationId, @RequestBody Map<String, String> body) {
        memory.rename(conversationId, body.get("title"));
        return R.success();
    }

    /**
     * 更新会话摘要（summary）
     *
     * @param conversationId 会话 ID
     * @param body           { "summary": "摘要内容" }
     * @return 空响应
     */
    @PutMapping("/conversations/{conversationId}/summary")
    public R<Void> updateSummary(@PathVariable String conversationId, @RequestBody Map<String, String> body) {
        memory.updateSummary(conversationId, body.get("summary"), null);
        return R.success();
    }
}
