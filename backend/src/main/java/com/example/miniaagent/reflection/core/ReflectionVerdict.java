package com.example.miniaagent.reflection.core;

/**
 * 一次反思的结论
 *
 * @param action        下一步动作
 * @param reason        判断理由（写入执行轨迹，便于事后评估反思质量）
 * @param suggestedTool 建议换用的工具 ID；仅 SWITCH_TOOL 时有意义
 */
public record ReflectionVerdict(ReflectionAction action, String reason, String suggestedTool) {

    public static ReflectionVerdict retry(String reason) {
        return new ReflectionVerdict(ReflectionAction.RETRY, reason, null);
    }

    public static ReflectionVerdict switchTool(String reason, String suggestedTool) {
        return new ReflectionVerdict(ReflectionAction.SWITCH_TOOL, reason, suggestedTool);
    }

    public static ReflectionVerdict abort(String reason) {
        return new ReflectionVerdict(ReflectionAction.ABORT, reason, null);
    }

    /**
     * @return 是否属于「可以再试一次」的结论
     */
    public boolean canRetry() {
        return action == ReflectionAction.RETRY || action == ReflectionAction.SWITCH_TOOL;
    }

    /**
     * 轨迹里存的一行结论，形如 {@code RETRY: 连接超时}
     *
     * @return 可读结论
     */
    public String toTraceText() {
        String text = action.name() + ": " + (reason == null ? "" : reason);
        if (action == ReflectionAction.SWITCH_TOOL && suggestedTool != null && !suggestedTool.isBlank()) {
            text += "（建议工具 " + suggestedTool + "）";
        }
        return text;
    }
}
