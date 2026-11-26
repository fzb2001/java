package com.example.miniaagent.reflection.core;

import com.example.miniaagent.agent.domain.AgentContext;

/**
 * 反思端口
 * <p>
 * Pipeline 只依赖这个接口，不感知判断是由模型做还是由规则做。
 * 实现必须遵守两条硬约束：
 * <ol>
 *   <li>绝不抛异常——失败返回 ABORT，由调用方走 Fail-Fast</li>
 *   <li>不做任何执行动作——它只输出结论</li>
 * </ol>
 */
public interface ReflectionPort {

    /**
     * 判断失败之后怎么走
     *
     * @param request 失败现场快照
     * @param context 执行上下文（用于累计 token 统计）
     * @return 反思结论，永不返回 null
     */
    ReflectionVerdict decide(ReflectionRequest request, AgentContext context);

    /**
     * 未启用反思时的实现：永远放弃，行为等价于改造前的 Fail-Fast
     *
     * @return noop 实现
     */
    static ReflectionPort noop() {
        return (request, context) -> ReflectionVerdict.abort("反思未启用");
    }
}
