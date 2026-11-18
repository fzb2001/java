package com.example.miniaagent.planner.port;

import java.util.List;

/**
 * 能力目录端口（Port）
 * <p>
 * Planner 需要知道"当前系统有哪些 action 可用"，但不应该直接依赖 Tool 模块。
 * 通过本端口把依赖倒置：Tool 模块提供实现，Planner 只面向接口。
 * <p>
 * 符合 AP-016: ExecutionPlan 不绑定 Tool，Planner 只输出 action 标识（见 docs/design/planner.md）
 */
public interface ActionCatalog {

    /**
     * 列出当前可用的 action
     *
     * @return 能力描述列表
     */
    List<ActionDescriptor> listActions();
}
