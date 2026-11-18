package com.example.miniaagent.tool.config;

import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.demo.AnalyzeMetricTool;
import com.example.miniaagent.tool.demo.GenerateReportTool;
import com.example.miniaagent.tool.demo.QueryMetricDeepTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

/**
 * Tool Registry 注册配置（当前由开发人员手工注册，见 docs/design/tool.md）
 * <p>
 * 由开发人员在此定义 Capability、Tool 及其 Metadata，并注册到 Tool Registry。
 * 接口已抽象为 Tool Registration，未来若需要自动发现可另起实现。
 * <p>
 * 本配置注册"服务器指标分析"（metric-analysis）能力域，其下包含四个 Tool：
 * - QueryMetricTool（QUERY_METRIC）：基础版，CPU / 内存 / 磁盘
 * - QueryMetricDeepTool（QUERY_METRIC_DEEP）：深度版，额外含负载 / 网络 / 进程数 / 采样
 * - AnalyzeMetricTool（ANALYZE_METRIC）：分析异常原因
 * - GenerateReportTool（GENERATE_REPORT）：生成报告
 * <p>
 * <b>为什么两个查询版本是不同 action</b>：曾经它们共用 QUERY_METRIC，目录会把两者折叠成
 * 一条描述，深度版的名字与适用场景对规划模型不可见（ADR-010）。拆开后规划模型能直接
 * 看到两档差异；执行侧候选唯一，选择器 short-circuit，反而少一次模型调用。
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class ToolRegistryConfig {

    private final DefaultToolRegistry toolRegistry;

    /**
     * 启动时注册默认能力域
     */
    @PostConstruct
    public void registerDefaultCapabilities() {
        Capability metricAnalysis = new Capability();
        metricAnalysis.setMetadata(CapabilityMetadata.builder()
                .capabilityId("metric-analysis")
                .name("服务器指标分析")
                .description("查询服务器运行指标、分析异常原因并生成文本报告")
                .type("METRIC_ANALYSIS")
                .build());

        metricAnalysis.addTool(new QueryMetricTool());
        metricAnalysis.addTool(new QueryMetricDeepTool());
        metricAnalysis.addTool(new AnalyzeMetricTool());
        metricAnalysis.addTool(new GenerateReportTool());

        toolRegistry.registerCapability(metricAnalysis);
        log.info("ToolRegistryConfig: default capabilities registered");
    }
}
