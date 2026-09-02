import { instance } from './index'
import type { ApiResponse, ConversationRecord, MessageRecord } from '@/types'

/**
 * 会话存储接口层（V2：MySQL 持久化）。
 *
 * 所有会话/消息数据均来自后端数据库（fzb001），
 * 会话在发送消息时由后端自动落库，前端不再使用 localStorage。
 */

/** 查询全部会话（按更新时间倒序） */
export const listConversations = () =>
  instance.get<ApiResponse<ConversationRecord[]>>('/memory/conversations')

/** 查询单个会话的消息列表 */
export const getConversationMessages = (conversationId: string) =>
  instance.get<ApiResponse<MessageRecord[]>>(`/memory/conversations/${conversationId}/messages`)

/** 重命名会话 */
export const renameConversation = (conversationId: string, title: string) =>
  instance.put<ApiResponse<void>>(`/memory/conversations/${conversationId}/title`, { title })

/** 删除会话（含消息） */
export const deleteConversation = (conversationId: string) =>
  instance.delete<ApiResponse<void>>(`/memory/conversations/${conversationId}`)
