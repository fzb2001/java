package com.example.miniaagent.tool.demo;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运维排查演示数据
 * <p>
 * 与 {@link MetricFixtures} 共用同一套服务器编号与指标数值，避免"查指标说 CPU 71%、
 * 查趋势说 CPU 40%"这种自相矛盾——多步诊断的每一步都在读同一份设定，
 * 否则模型会把矛盾当成新证据，得出看起来合理但完全错误的结论。
 * <p>
 * 本次演示的故障剧本（不是随机数据，四个数据源指向同一件事）：
 * order-service（server-002）P99 从 120ms 涨到 1240ms，
 * 但 server-002 自身指标正常（CPU 42%）——瓶颈在下游 mysql-primary（server-003）：
 * 新上线的订单列表查询缺复合索引，全表扫描 124 万行，buffer pool 命中率掉到 91%，
 * 内存被推到 88%，连接池被打满后又放大了延迟。
 * <p>
 * 另有一条干扰项：server-001（portal-web）CPU 95%，来自导出批处理任务，与订单链路无关。
 * 真实排查里这种噪音一定会出现，数据里留着它，才能看出工具链是在"定位"还是在"附和"。
 */
final class OpsFixtures {

    static final String DEFAULT_SERVER_ID = MetricFixtures.DEFAULT_SERVER_ID;

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * serverId → 该机器承载的主服务
     */
    private static final Map<String, String> SERVER_SERVICE = Map.of(
            "server-001", "portal-web",
            "server-002", "order-service",
            "server-003", "mysql-primary",
            "server-004", "redis-cache");

    private OpsFixtures() {
    }

    /**
     * 集群清单，可按角色 / 状态过滤（两个参数都可选）
     */
    static Map<String, Object> servers(String role, String status) {
        List<Map<String, Object>> all = new ArrayList<>();
        all.add(server("server-001", "web-server-001", "web", "portal-web", 95, 82, 55, "CRITICAL"));
        all.add(server("server-002", "app-server-002", "app", "order-service", 42, 58, 63, "NORMAL"));
        all.add(server("server-003", "db-server-003", "db", "mysql-primary", 71, 88, 76, "WARNING"));
        all.add(server("server-004", "cache-server-004", "cache", "redis-cache", 23, 44, 31, "NORMAL"));

        String roleFilter = normalizeLower(role);
        String statusFilter = normalizeUpper(status);
        List<Map<String, Object>> matched = all.stream()
                .filter(s -> roleFilter == null || roleFilter.equals(s.get("role")))
                .filter(s -> statusFilter == null || statusFilter.equals(s.get("status")))
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", matched.size());
        result.put("roleFilter", roleFilter == null ? "ALL" : roleFilter);
        result.put("servers", matched);
        return result;
    }

    /**
     * 服务清单：只给"有哪些服务、部署在哪、依赖谁"，不含实时指标
     */
    static Map<String, Object> services() {
        List<Map<String, Object>> list = List.of(
                service("portal-web", "门户前端", "server-001", "前端组", "CRITICAL", "v3.8.1", 2,
                        List.of("order-service")),
                service("order-service", "订单服务", "server-002", "交易组", "DEGRADED", "v2.14.3", 2,
                        List.of("mysql-primary", "redis-cache")),
                service("mysql-primary", "订单主库", "server-003", "DBA", "WARNING", "8.0.44", 1,
                        List.of()),
                service("redis-cache", "缓存集群", "server-004", "基础架构", "HEALTHY", "7.2.4", 1,
                        List.of()));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", list.size());
        result.put("services", list);
        return result;
    }

    /**
     * 单个服务的运行态：实例、依赖、最近发布、入口指标
     * <p>
     * 与 {@link #traces} 的区别：这里看"服务整体健不健康、依赖谁"，链路统计看"慢在哪一段"。
     */
    static Map<String, Object> serviceStatus(String serviceName) {
        String name = serviceName == null || serviceName.isBlank() ? "order-service" : serviceName.trim();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("service", name);

        switch (name) {
            case "portal-web" -> {
                result.put("server", "server-001");
                result.put("status", "DEGRADED");
                result.put("p99Ms", 320);
                result.put("errorRate", 0.002);
                result.put("instances", List.of(instance("web-server-001:80", true, 95),
                        instance("web-server-001:8080", true, 93)));
                result.put("dependencies", List.of(dependency("order-service", "DEGRADED", 1240)));
                result.put("lastDeploy", LocalDateTime.now().minusDays(1).withNano(0).format(TS) + " v3.8.1");
            }
            case "mysql-primary" -> {
                result.put("server", "server-003");
                result.put("status", "WARNING");
                result.put("p99Ms", 1600);
                result.put("errorRate", 0.0);
                result.put("instances", List.of(instance("db-server-003:3306", true, 71)));
                result.put("dependencies", List.of());
                result.put("lastDeploy", LocalDateTime.now().minusDays(7).withNano(0).format(TS) + " 参数组调整");
            }
            case "redis-cache" -> {
                result.put("server", "server-004");
                result.put("status", "HEALTHY");
                result.put("p99Ms", 3);
                result.put("errorRate", 0.0);
                result.put("instances", List.of(instance("cache-server-004:6379", true, 23)));
                result.put("dependencies", List.of());
                result.put("lastDeploy", LocalDateTime.now().minusDays(12).withNano(0).format(TS) + " v7.2.4");
            }
            default -> {
                result.put("service", "order-service");
                result.put("server", "server-002");
                result.put("status", "DEGRADED");
                result.put("p99Ms", 1240);
                result.put("errorRate", 0.084);
                result.put("instances", List.of(instance("app-server-002:8080", true, 42),
                        instance("app-server-002:8081", true, 39)));
                result.put("dependencies", List.of(
                        dependency("mysql-primary", "WARNING", 1180),
                        dependency("redis-cache", "HEALTHY", 3)));
                result.put("lastDeploy", LocalDateTime.now().minusHours(2).withNano(0).format(TS)
                        + " v2.14.3（订单列表支持按状态过滤）");
            }
        }
        return result;
    }

    /**
     * 指标趋势：近 windowMinutes 分钟的采样点 + 汇总
     * <p>
     * 提供均值/峰值/方向，是因为"当前值"看不出是在恶化还是在恢复——
     * 而"要不要马上处置"恰恰取决于斜率。
     */
    static Map<String, Object> trend(String serverId, int windowMinutes) {
        String id = normalizeServer(serverId);
        int window = windowMinutes <= 0 ? 60 : Math.min(windowMinutes, 360);
        int points = 10;
        int stepMinutes = Math.max(1, window / points);

        int[] cpu;
        int[] mem;
        int[] iowait;
        int[] qps;
        int[] conn;
        String direction;
        List<String> breaches = new ArrayList<>();

        switch (id) {
            case "server-003" -> {
                cpu = new int[]{62, 63, 64, 66, 67, 68, 69, 70, 71, 71};
                mem = new int[]{78, 79, 80, 81, 83, 84, 85, 86, 87, 88};
                iowait = new int[]{12, 14, 15, 18, 20, 23, 26, 28, 30, 31};
                qps = new int[]{320, 410, 520, 640, 760, 880, 990, 1080, 1150, 1180};
                conn = new int[]{40, 62, 84, 108, 130, 152, 168, 180, 192, 196};
                direction = "持续恶化";
                breaches.add("内存 88% 超过 85% 阈值，已持续 23 分钟");
                breaches.add("iowait 31% 超过 20% 基线，磁盘读成为瓶颈");
                breaches.add("连接数 196 / 上限 200，接近打满");
            }
            case "server-001" -> {
                cpu = new int[]{88, 89, 90, 91, 92, 93, 94, 94, 95, 95};
                mem = new int[]{78, 79, 80, 80, 81, 81, 82, 82, 82, 82};
                iowait = new int[]{2, 2, 3, 3, 3, 4, 4, 4, 4, 4};
                qps = new int[]{210, 205, 198, 190, 186, 180, 176, 172, 170, 168};
                conn = new int[]{30, 30, 31, 31, 32, 32, 33, 33, 34, 34};
                direction = "高位持平";
                breaches.add("CPU 95% 超过 90% 严重阈值");
            }
            case "server-002" -> {
                cpu = new int[]{40, 41, 40, 42, 43, 42, 41, 42, 42, 42};
                mem = new int[]{57, 57, 58, 58, 58, 58, 58, 58, 58, 58};
                iowait = new int[]{1, 1, 2, 2, 2, 2, 2, 2, 2, 2};
                qps = new int[]{190, 195, 198, 200, 198, 196, 197, 196, 196, 196};
                conn = new int[]{18, 19, 20, 20, 20, 20, 20, 20, 20, 20};
                direction = "平稳";
            }
            default -> {
                cpu = new int[]{22, 23, 22, 23, 24, 23, 23, 22, 23, 23};
                mem = new int[]{43, 44, 44, 44, 45, 44, 44, 44, 44, 44};
                iowait = new int[]{0, 0, 1, 1, 1, 1, 1, 1, 1, 1};
                qps = new int[]{820, 830, 825, 840, 838, 835, 830, 828, 826, 825};
                conn = new int[]{52, 53, 52, 54, 53, 53, 52, 53, 53, 52};
                direction = "平稳";
            }
        }

        LocalDateTime base = LocalDateTime.now().minusMinutes((long) stepMinutes * (points - 1)).withNano(0);
        List<Map<String, Object>> samples = new ArrayList<>();
        for (int i = 0; i < points; i++) {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("time", base.plusMinutes((long) stepMinutes * i).format(HM));
            point.put("cpu", cpu[i]);
            point.put("mem", mem[i]);
            point.put("iowait", iowait[i]);
            point.put("qps", qps[i]);
            point.put("connections", conn[i]);
            samples.add(point);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("cpuAvg", avg(cpu));
        summary.put("cpuPeak", max(cpu));
        summary.put("memAvg", avg(mem));
        summary.put("memPeak", max(mem));
        summary.put("qpsStart", qps[0]);
        summary.put("qpsEnd", qps[points - 1]);
        summary.put("direction", direction);
        summary.put("breaches", breaches);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverId", id);
        result.put("windowMinutes", window);
        result.put("stepMinutes", stepMinutes);
        result.put("summary", summary);
        result.put("samples", samples);
        return result;
    }

    /**
     * 日志检索
     * <p>
     * target 同时接受服务器 ID 与服务名：排查时模型两种叫法都会用，
     * 让工具做归一化，比在提示词里要求模型"必须传 serverId"更可靠。
     */
    static Map<String, Object> logs(String target, String level, int limit) {
        String normalized = normalizeTarget(target);
        String levelFilter = normalizeUpper(level);
        int cap = limit <= 0 ? 20 : Math.min(limit, 50);

        List<Map<String, Object>> entries = new ArrayList<>();
        switch (normalized) {
            case "order-service" -> {
                entries.add(logEntry(9, "WARN", "HikariPool-1",
                        "Connection is not available, request timed out after 2000ms (total=20, active=20, idle=0)"));
                entries.add(logEntry(7, "ERROR", "OrderQueryService",
                        "selectOrdersByUser took 1180ms (threshold 200ms), userId=88213, status=PAID"));
                entries.add(logEntry(6, "WARN", "OrderQueryService",
                        "retry 1/3 after SQLTimeoutException, endpoint=GET /api/orders"));
                entries.add(logEntry(4, "ERROR", "GlobalExceptionHandler",
                        "500 GET /api/orders?status=PAID java.sql.SQLTimeoutException: Statement cancelled due to timeout"));
                entries.add(logEntry(3, "WARN", "CircuitBreaker",
                        "inventory-service open, failureRate=61%, slowCallRate=48%"));
                entries.add(logEntry(1, "INFO", "OrderQueryService",
                        "p99=1240ms p95=880ms errorRate=8.4% over last 5 minutes"));
            }
            case "mysql-primary" -> {
                entries.add(logEntry(10, "WARN", "SlowQuery",
                        "SELECT * FROM orders WHERE user_id=? AND status IN (...) ORDER BY created_at DESC LIMIT 20; "
                                + "rows_examined=1240000 time=1.62s"));
                entries.add(logEntry(8, "WARN", "InnoDB",
                        "Buffer pool hit rate 91.2% (baseline 99.7%), pages read from disk 18400/s"));
                entries.add(logEntry(6, "WARN", "System",
                        "Memory usage 88%, swap in 128MB/s"));
                entries.add(logEntry(4, "INFO", "Connection",
                        "threads_connected=196 threads_running=38 max_connections=200"));
                entries.add(logEntry(2, "WARN", "Connection",
                        "Aborted connection 4412 (client timeout while waiting for query result)"));
                entries.add(logEntry(1, "INFO", "SlowQuery", "slow query count last 10m = 412 (baseline 3)"));
            }
            case "portal-web" -> {
                entries.add(logEntry(12, "WARN", "ExportJob",
                        "batch-export-20261127 started, type=cpu-intensive, expected to consume 4 cores"));
                entries.add(logEntry(6, "INFO", "ExportJob", "batch-export progress 68%"));
                entries.add(logEntry(1, "INFO", "ExportJob", "batch-export finished, 412000 rows, took 11m"));
            }
            case "redis-cache" -> {
                entries.add(logEntry(5, "INFO", "Redis", "connected_clients=126 used_memory=3.1GB evicted_keys=0"));
                entries.add(logEntry(1, "INFO", "Redis", "hit rate 98.9%, p99 latency 3ms"));
            }
            default -> {
                // 未知目标不编造日志：返回空集，让模型自己说"没有该目标的日志"
            }
        }

        List<Map<String, Object>> matched = entries.stream()
                .filter(e -> levelFilter == null || levelFilter.equals(e.get("level")))
                .limit(cap)
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("target", normalized);
        result.put("level", levelFilter == null ? "ALL" : levelFilter);
        result.put("count", matched.size());
        result.put("logs", matched);
        if (matched.isEmpty()) {
            result.put("note", "该目标在时间窗内没有匹配日志；请确认 target 是服务器ID或服务名");
        }
        return result;
    }

    /**
     * 活跃告警，可按状态 / 级别过滤
     */
    static Map<String, Object> alerts(String status, String severity) {
        List<Map<String, Object>> all = new ArrayList<>();
        all.add(alert("INC-0142", "P1", "firing", "order-service",
                "P99 延迟 1240ms 超过 500ms 阈值", 8, "latency_p99 > 500ms for 5m"));
        all.add(alert("INC-0143", "P2", "firing", "server-003",
                "内存使用率 88% 超过 85% 阈值", 6, "memory_usage > 85% for 10m"));
        all.add(alert("INC-0144", "P3", "firing", "server-001",
                "CPU 使用率 95% 超过 90% 阈值", 12, "cpu_usage > 90% for 10m"));
        all.add(alert("INC-0139", "P3", "resolved", "redis-cache",
                "连接数抖动（已恢复）", 0, "connected_clients > 200"));

        String statusFilter = normalizeLower(status);
        String severityFilter = normalizeUpper(severity);
        List<Map<String, Object>> matched = all.stream()
                .filter(a -> statusFilter == null || statusFilter.equals(a.get("status")))
                .filter(a -> severityFilter == null || severityFilter.equals(a.get("severity")))
                .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", matched.size());
        result.put("firingCount", matched.stream().filter(a -> "firing".equals(a.get("status"))).count());
        result.put("alerts", matched);
        return result;
    }

    /**
     * 服务链路统计：慢在哪个 span 段
     * <p>
     * 这是从"机器视角"切到"请求视角"的关键一步——机器指标正常但服务慢时，
     * 只有 span 占比能指出瓶颈在下游 DB 还是在本机应用代码。
     */
    static Map<String, Object> traces(String serviceName) {
        String name = serviceName == null || serviceName.isBlank() ? "order-service" : serviceName.trim();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("service", name);

        switch (name) {
            case "portal-web" -> {
                result.put("requestCount", 10080);
                result.put("p99Ms", 320);
                result.put("p95Ms", 240);
                result.put("avgMs", 88);
                result.put("errorRate", 0.002);
                result.put("spanBreakdown", links("app", 62, "call.order-service", 34, "network", 4));
                result.put("slowestEndpoints", List.of(endpoint("GET /", 8120, 210),
                        endpoint("GET /orders", 1960, 1240)));
                result.put("topErrors", List.of());
            }
            case "mysql-primary" -> {
                result.put("requestCount", 70800);
                result.put("p99Ms", 1600);
                result.put("p95Ms", 420);
                result.put("avgMs", 46);
                result.put("errorRate", 0.0);
                result.put("spanBreakdown", links("sql.execute", 96, "lock.wait", 4));
                result.put("slowestEndpoints", List.of(
                        endpoint("SELECT orders (user_id,status)", 8402, 1180)));
                result.put("topErrors", List.of());
            }
            case "redis-cache" -> {
                result.put("requestCount", 118000);
                result.put("p99Ms", 3);
                result.put("p95Ms", 2);
                result.put("avgMs", 1);
                result.put("errorRate", 0.0);
                result.put("spanBreakdown", links("cache.get", 100));
                result.put("slowestEndpoints", List.of(endpoint("GET order:*", 118000, 3)));
                result.put("topErrors", List.of());
            }
            default -> {
                result.put("service", "order-service");
                result.put("requestCount", 11760);
                result.put("p99Ms", 1240);
                result.put("p95Ms", 880);
                result.put("avgMs", 265);
                result.put("errorRate", 0.084);
                result.put("spanBreakdown", links("db.query", 82, "app", 11, "network", 4, "cache.get", 3));
                result.put("slowestEndpoints", List.of(
                        endpoint("GET /api/orders", 8402, 1180),
                        endpoint("POST /api/orders", 3120, 640)));
                result.put("topErrors", List.of(
                        errorSummary("java.sql.SQLTimeoutException", 986),
                        errorSummary("InventoryTimeoutException", 62)));
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- 下面是小工具方法

    private static Map<String, Object> server(String id, String hostname, String role, String service,
                                              int cpu, int mem, int disk, String status) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("serverId", id);
        map.put("hostname", hostname);
        map.put("role", role);
        map.put("primaryService", service);
        map.put("region", "cn-east-1");
        map.put("cpu", cpu);
        map.put("mem", mem);
        map.put("disk", disk);
        map.put("status", status);
        return map;
    }

    private static Map<String, Object> service(String name, String displayName, String server, String owner,
                                               String status, String version, int instanceCount,
                                               List<String> deps) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("displayName", displayName);
        map.put("server", server);
        map.put("owner", owner);
        map.put("status", status);
        map.put("version", version);
        map.put("instanceCount", instanceCount);
        map.put("dependencies", deps);
        return map;
    }

    private static Map<String, Object> instance(String host, boolean up, int cpu) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("host", host);
        map.put("up", up);
        map.put("cpu", cpu);
        return map;
    }

    private static Map<String, Object> dependency(String name, String status, long latencyMs) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("status", status);
        map.put("latencyMs", latencyMs);
        return map;
    }

    private static Map<String, Object> logEntry(int minutesAgo, String level, String logger, String message) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("time", LocalDateTime.now().minusMinutes(minutesAgo).withNano(0).format(TS));
        map.put("level", level);
        map.put("logger", logger);
        map.put("message", message);
        return map;
    }

    private static Map<String, Object> alert(String alertId, String severity, String status, String target,
                                             String title, int durationMinutes, String rule) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("alertId", alertId);
        map.put("severity", severity);
        map.put("status", status);
        map.put("target", target);
        map.put("title", title);
        map.put("startedAt", LocalDateTime.now().minusMinutes(durationMinutes == 0 ? 45 : durationMinutes)
                .withNano(0).format(TS));
        map.put("durationMinutes", durationMinutes);
        map.put("rule", rule);
        return map;
    }

    private static Map<String, Object> endpoint(String path, long count, long p99Ms) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("endpoint", path);
        map.put("count", count);
        map.put("p99Ms", p99Ms);
        return map;
    }

    private static Map<String, Object> errorSummary(String type, long count) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", type);
        map.put("count", count);
        return map;
    }

    /**
     * span 占比：按 名称,百分比 成对传入，便于阅读
     */
    private static Map<String, Object> links(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    private static int avg(int[] values) {
        int sum = 0;
        for (int value : values) {
            sum += value;
        }
        return values.length == 0 ? 0 : sum / values.length;
    }

    private static int max(int[] values) {
        int max = Integer.MIN_VALUE;
        for (int value : values) {
            max = Math.max(max, value);
        }
        return max;
    }

    /**
     * 服务器 ID 与服务名互转：趋势查询传 mysql-primary 也能落到 server-003
     * <p>
     * 原因是计划是一次性生成的，模型在规划时看不到服务清单的返回值，
     * 却往往已经从主诉里知道了服务名。让工具接受两种标识，比要求模型先猜出映射更可靠。
     */
    private static String normalizeServer(String serverId) {
        if (serverId == null || serverId.isBlank()) {
            return DEFAULT_SERVER_ID;
        }
        String value = serverId.trim().toLowerCase();
        if (SERVER_SERVICE.containsKey(value)) {
            return value;
        }
        for (Map.Entry<String, String> entry : SERVER_SERVICE.entrySet()) {
            if (entry.getValue().equals(value)) {
                return entry.getKey();
            }
        }
        return value;
    }

    /**
     * 服务器 ID 与服务名互转：两种叫法都落到服务名上
     */
    private static String normalizeTarget(String target) {
        if (target == null || target.isBlank()) {
            return "order-service";
        }
        String value = target.trim().toLowerCase();
        return SERVER_SERVICE.getOrDefault(value, value);
    }

    private static String normalizeLower(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase();
    }

    private static String normalizeUpper(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase();
    }
}
