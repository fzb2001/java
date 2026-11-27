package com.example.miniaagent.tool.config;

import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.demo.AnalyzeMetricTool;
import com.example.miniaagent.tool.demo.CorrelateEvidenceTool;
import com.example.miniaagent.tool.demo.GenerateReportTool;
import com.example.miniaagent.tool.demo.ListAlertsTool;
import com.example.miniaagent.tool.demo.ListServersTool;
import com.example.miniaagent.tool.demo.ListServicesTool;
import com.example.miniaagent.tool.demo.PlanRemediationTool;
import com.example.miniaagent.tool.demo.QueryLogsTool;
import com.example.miniaagent.tool.demo.QueryMetricDeepTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.demo.QueryMetricTrendTool;
import com.example.miniaagent.tool.demo.QueryServiceStatusTool;
import com.example.miniaagent.tool.demo.TraceRequestTool;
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
 * 注册四个能力域、共十三个 Tool：
 * <ul>
 *   <li><b>metric-analysis</b>（机器视角的资源指标）：QUERY_METRIC / QUERY_METRIC_DEEP /
 *       QUERY_METRIC_TREND / ANALYZE_METRIC / GENERATE_REPORT</li>
 *   <li><b>service-topology</b>（业务视角的服务与依赖）：LIST_SERVERS / LIST_SERVICES / QUERY_SERVICE_STATUS</li>
 *   <li><b>observability</b>（事后取证）：QUERY_LOGS / LIST_ALERTS / TRACE_REQUEST</li>
 *   <li><b>ops-diagnosis</b>（收口判断）：CORRELATE_EVIDENCE / PLAN_REMEDIATION</li>
 * </ul>
 * <p>
 * <b>为什么能力域按「视角」而不是按「技术栈」划分</b>：Capability 的意义是让选择器在同类工具里挑实现，
 * 而排查时真正需要区分的是「我在看机器、看服务，还是看请求」——这三个视角各自有独立的候选集，
 * 混在一起会让选择器在「查日志还是查指标」这种本应由 Planner 决定的问题上做二次猜测。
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
        toolRegistry.registerCapability(capability("metric-analysis", "服务器指标分析",
                "查询资源指标、判断阈值异常、看趋势，并产出文本报告", "METRIC_ANALYSIS",
                new QueryMetricTool(),
                new QueryMetricDeepTool(),
                new QueryMetricTrendTool(),
                new AnalyzeMetricTool(),
                new GenerateReportTool()));

        toolRegistry.registerCapability(capability("service-topology", "服务拓扑",
                "维护机器与业务的映射：哪个服务部署在哪台机器、依赖谁、当前是否可用", "SERVICE_TOPOLOGY",
                new ListServersTool(),
                new ListServicesTool(),
                new QueryServiceStatusTool()));

        toolRegistry.registerCapability(capability("observability", "可观测取证",
                "从日志、告警、链路里取事后证据，回答具体报了什么错、慢在哪一段", "OBSERVABILITY",
                new QueryLogsTool(),
                new ListAlertsTool(),
                new TraceRequestTool()));

        toolRegistry.registerCapability(capability("ops-diagnosis", "运维诊断",
                "把多源证据关联成根因排序，并据此产出可审批的处置方案", "OPS_DIAGNOSIS",
                new CorrelateEvidenceTool(),
                new PlanRemediationTool()));

        log.info("ToolRegistryConfig: default capabilities registered, capabilities={}, tools={}",
                toolRegistry.getCapabilities().size(),
                toolRegistry.getCapabilities().stream().mapToInt(c -> c.getTools().size()).sum());
    }

    /**
     * 组装一个能力域
     */
    private Capability capability(String capabilityId, String name, String description, String type,
                                  Tool... tools) {
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId(capabilityId)
                .name(name)
                .description(description)
                .type(type)
                .build());
        for (Tool tool : tools) {
            capability.addTool(tool);
        }
        return capability;
    }
}
