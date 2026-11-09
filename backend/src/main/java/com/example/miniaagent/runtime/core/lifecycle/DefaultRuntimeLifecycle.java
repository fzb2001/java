package com.example.miniaagent.runtime.core.lifecycle;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.Pipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Runtime 生命周期默认实现
 * <p>
 * 负责管理 Agent 执行的完整生命周期：
 * start() → Pipeline.execute() → finish() / failed()
 * <p>
 * 在各个阶段执行状态转换和钩子回调。
 * <p>
 * 本组件为无状态单例：阶段状态保存在 AgentContext 中（AP-007），
 * 并发请求各自持有独立的 context，互不干扰。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultRuntimeLifecycle implements RuntimeLifecycle {

    private final Pipeline pipeline;

    @Override
    public RuntimeResult start(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== 生命周期开始 ==========");
        log.debug("Agent: {}", agent.getName());
        log.info("阶段变更: {} -> {}", context.getLifecycleStage(), LifecycleStage.STARTED);

        context.setLifecycleStage(LifecycleStage.STARTED);

        log.debug("状态变更为 RUNNING");
        context.setState(State.RUNNING);

        log.info("生命周期开始阶段完成");
        return result;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== 生命周期执行 ==========");
        log.info("阶段变更: {} -> {}", context.getLifecycleStage(), LifecycleStage.EXECUTING);

        context.setLifecycleStage(LifecycleStage.EXECUTING);

        log.debug("执行 Pipeline...");
        result = pipeline.execute(agent, context, result);

        log.info("生命周期执行阶段完成");
        return result;
    }

    @Override
    public RuntimeResult finish(Agent agent, AgentContext context, RuntimeResult result) {
        // 防御：失败结果不得被 finish 覆盖（调用方应改走 failed()）
        if (Boolean.FALSE.equals(result.getSuccess())) {
            log.warn("result 已标记为失败，跳过 finish 覆盖");
            return result;
        }

        log.info("========== 生命周期结束 ==========");
        log.info("阶段变更: {} -> {}", context.getLifecycleStage(), LifecycleStage.FINISHED);

        context.setLifecycleStage(LifecycleStage.FINISHED);

        log.debug("状态变更为 FINISHED");
        context.setState(State.FINISHED);

        result.setSuccess(true);
        result.setMessage("Execution completed successfully");

        log.info("生命周期结束阶段完成");
        return result;
    }

    @Override
    public RuntimeResult failed(Agent agent, AgentContext context, RuntimeResult result, Exception e) {
        log.warn("========== 生命周期失败 ==========");
        log.warn("阶段变更: {} -> {}", context.getLifecycleStage(), LifecycleStage.FAILED);

        context.setLifecycleStage(LifecycleStage.FAILED);

        log.error("Runtime 执行失败", e);

        log.debug("状态变更为 FAILED");
        context.setState(State.FAILED);

        result.setSuccess(false);
        result.setMessage("Execution failed: " + e.getMessage());
        result.setErrorMessage(e.getMessage());

        log.info("生命周期失败阶段处理完成");
        return result;
    }

    @Override
    public LifecycleStage getCurrentStage(AgentContext context) {
        return context.getLifecycleStage();
    }
}