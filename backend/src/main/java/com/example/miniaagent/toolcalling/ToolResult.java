package com.example.miniaagent.toolcalling;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tool 执行结果（Observation）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolResult {

    /** 执行状态 */
    private ToolResultStatus status;

    /** 结果数据（成功时为业务数据，失败时为错误信息） */
    private Object result;

    public static ToolResult success(Object result) {
        return new ToolResult(ToolResultStatus.SUCCESS, result);
    }

    public static ToolResult failed(Object error) {
        return new ToolResult(ToolResultStatus.FAILED, error);
    }
}
