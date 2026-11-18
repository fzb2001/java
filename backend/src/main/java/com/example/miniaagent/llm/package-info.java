/**
 * LLM（大语言模型）模块
 * <p>
 * 承载 OpenAI 兼容协议的客户端、规划器（LlmPlanner）、工具选择器（LlmToolSelector）
 * 以及 SSE 流式解析。规划与作答都强依赖本模块，未配置时执行会直接失败。
 */
package com.example.miniaagent.llm;