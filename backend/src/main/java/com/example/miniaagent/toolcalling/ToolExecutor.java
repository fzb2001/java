package com.example.miniaagent.toolcalling;

/**
 * ToolExecutor：Tool Calling 与 Tool 实现之间的执行边界
 * <p>
 * ToolRequest → 找到对应 Tool → 执行 Tool → 返回 ToolResult。
 * 不包含任何业务逻辑。
 */
public interface ToolExecutor {

    /**
     * 执行一次 Tool 调用
     *
     * @param request Tool 请求（toolCode + arguments）
     * @return 执行结果；Tool 不存在 / 参数错误 / 执行异常时返回 FAILED
     */
    ToolResult execute(ToolRequest request);
}
