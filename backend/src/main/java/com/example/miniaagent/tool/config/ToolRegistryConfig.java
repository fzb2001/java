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
 * Tool Registry 注册配置（V1 开发人员手工注册，ADR-006）
 * <p>
 * 由开发人员在此定义 Capability、Tool 及其 Metadata，并注册到 Tool Registry。
 * 接口抽象为 Tool Registration，未来可扩展自动发现 / MCP（ADR-007）。
 * <p>
 * 本配置注册"服务器指标分析"（metric-analysis）能力域，其下包含四个 Tool：
 * - QueryMetricTool（QUERY_METRIC）：基础版，CPU / 内存 / 磁盘
 * - QueryMetricDeepTool（QUERY_METRIC）：深度版，额外含负载 / 网络 / 进程数 / 采样
 * - AnalyzeMetricTool（ANALYZE_METRIC）：分析异常原因
 * - GenerateReportTool（GENERATE_REPORT）：生成报告
 * <p>
 * 同一 action 下注册两个实现，构成 LLM Tool 选择器的真实决策空间；
 * 注册顺序决定规则回退的默认选择（基础版在前）。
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
