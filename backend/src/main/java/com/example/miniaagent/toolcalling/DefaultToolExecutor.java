package com.example.miniaagent.toolcalling;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * ToolExecutor 默认实现
 * <p>
 * 职责：根据 ToolRequest.toolCode 通过 ToolRegistry 找到 Tool 并执行。
 * 不包含业务逻辑。
 * <p>
 * 错误处理（V1 最小链路）：
 * - Tool 不存在 → FAILED
 * - Tool 执行异常 → FAILED
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultToolExecutor implements ToolExecutor {

    private final ToolRegistry toolRegistry;

    @Override
    public ToolResult execute(ToolRequest request) {
        if (request == null || request.getToolCode() == null || request.getToolCode().isBlank()) {
            return ToolResult.failed("ToolRequest.toolCode 不能为空");
        }
        Tool tool = toolRegistry.getTool(request.getToolCode());
        if (tool == null) {
            return ToolResult.failed("Tool not found: " + request.getToolCode());
        }
        try {
            log.info("Executing tool: {} args={}", request.getToolCode(), request.getArguments());
            ToolResult result = tool.execute(request.getArguments());
            if (result == null || result.getStatus() == null) {
                return ToolResult.failed("Tool returned null result: " + request.getToolCode());
            }
            return result;
        } catch (Exception e) {
            log.error("Tool execution failed: {}", request.getToolCode(), e);
            return ToolResult.failed("Tool execution error: " + e.getMessage());
        }
    }
}
