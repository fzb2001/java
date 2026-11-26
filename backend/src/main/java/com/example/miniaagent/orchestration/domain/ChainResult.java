package com.example.miniaagent.orchestration.domain;

import java.util.List;

/**
 * 一次串行协作的完整结果
 *
 * @param chainId      协作链 ID，链上每条 trace 共享该值
 * @param success      整条链是否全部成功
 * @param errorMessage 失败原因（取第一个失败阶段）
 * @param durationMs   整条链耗时
 * @param stages       按执行顺序排列的阶段
 */
public record ChainResult(String chainId,
                          boolean success,
                          String errorMessage,
                          long durationMs,
                          List<ChainStage> stages) {
}
