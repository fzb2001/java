package com.example.miniaagent.loop;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 工具循环配置
 * <p>
 * 通过 {@code app.loop.*} 配置。开关默认开启——这是 V3 的主执行路径；
 * 保留 {@code enabled=false} 是为了让计划模式（LLM 一次性出计划 + 固定步执行）仍可回退对照，
 * 排查「是循环的问题还是工具的问题」时很有用。
 */
@Data
@ConfigurationProperties(prefix = "app.loop")
public class AgentLoopProperties {

    /**
     * 是否用工具循环替代「一次性计划」执行路径
     */
    private boolean enabled = true;

    /**
     * 最大轮次（一次模型调用算一轮，一轮里可以包含多个工具调用）
     * <p>
     * 只是兜底：正常收尾由模型自己判断（不再返回 tool_calls 即结束）。
     * 设成 8 是因为复杂排查通常 3-5 轮就收敛，超出多半是模型在绕圈。
     */
    private int maxTurns = 8;

    /**
     * 最大工具调用次数（跨轮累计）
     * <p>
     * 与轮次分开限制：一轮里模型可能并行发多个调用，只限轮次挡不住单轮刷 10 个工具。
     */
    private int maxToolCalls = 20;

    /**
     * 单次工具结果回灌给模型的最大字符数
     * <p>
     * 必须截断：一条完整日志或报告动辄上万字，原样回灌两轮就能把上下文挤爆，
     * 而模型真正需要的是「结论 + 关键字段」，不是全量报文。
     */
    private int maxToolResultChars = 4000;

    /**
     * 采样温度
     * <p>
     * 工具调用需要稳定复现，默认低温；不要与作答温度混用，作答走的是同一次调用的输出。
     */
    private Double temperature = 0.2D;
}
