import type { ChatConversation, ChatMessage } from '@/types'

/**
 * 会话存储接口层。
 *
 * 当前实现基于 localStorage（键名 agent.chat.conversations）。
 * 接口签名已按后端持久化形态预留，未来接入后端时仅需替换本文件实现，
 * 上层（stores/chat.ts）无需改动。
 */

const STORAGE_KEY = 'agent.chat.conversations'

function readAll(): ChatConversation[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return []
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function writeAll(list: ChatConversation[]): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(list))
}

/** 查询全部会话（按更新时间倒序） */
export async function listConversations(): Promise<ChatConversation[]> {
  const list = readAll()
  return list.sort((a, b) => b.updatedAt - a.updatedAt)
}

/** 查询单个会话的消息列表 */
export async function getConversationMessages(id: string): Promise<ChatMessage[]> {
  const conv = readAll().find((c) => c.id === id)
  return conv ? conv.messages : []
}

/** 保存会话（新增或整体覆盖） */
export async function saveConversation(conversation: ChatConversation): Promise<void> {
  const list = readAll()
  const index = list.findIndex((c) => c.id === conversation.id)
  if (index >= 0) {
    list[index] = conversation
  } else {
    list.push(conversation)
  }
  writeAll(list)
}

/** 删除会话 */
export async function deleteConversation(id: string): Promise<void> {
  writeAll(readAll().filter((c) => c.id !== id))
}
