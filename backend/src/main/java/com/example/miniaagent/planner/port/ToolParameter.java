package com.example.miniaagent.planner.port;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 能力参数契约（Planner 侧）
 * <p>
 * 把 Tool 元数据里的参数说明归一化成结构化字段，供三处消费：
 * <ul>
 *   <li>提示词渲染：模型看到的是「类型 + 是否必填 + 说明」，不是一段中文散文</li>
 *   <li>解析校验：{@link #scalar()} 判断该参数能否直接写字面量，
 *       替代原先按字符串前缀猜测类型的做法</li>
 *   <li>将来切换原生 function calling 时，可直接映射成 JSON Schema</li>
 * </ul>
 * <p>
 * <b>为什么不改 ToolMetadata 的字段类型</b>：ToolMetadata 是 Tool 侧的契约，
 * 四个 Tool 实现都按「参数名 → 一句中文」在写；归一化放在适配器
 * {@code ToolActionCatalog} 里完成，Tool 侧一行都不用动。
 * 老写法（字符串）与新写法（结构化 Map）由 {@link #parse} 同时支持，可渐进迁移。
 *
 * @param name          参数名，必须与 Tool 读取的 key 完全一致
 * @param type          类型词，如 String / int / Object / List
 * @param required      是否必填
 * @param description   说明（已剥掉类型前缀与「可选」字样）
 * @param allowedValues 枚举取值，无枚举时为空列表
 * @param example       示例值，无示例时为 null
 */
public record ToolParameter(String name,
                            String type,
                            boolean required,
                            String description,
                            List<String> allowedValues,
                            String example) {

    /**
     * 可以接收字面量的类型；其余（Object / List 等）必须用 $.outputKey 引用上游结果
     */
    private static final List<String> SCALAR_TYPES = List.of(
            "String", "int", "Integer", "long", "Long", "double", "Double",
            "float", "Float", "boolean", "Boolean", "Number");

    /**
     * 老写法 "String，服务器ID（可选，默认 server-001）" 的分隔符
     */
    private static final Pattern TYPE_SEPARATOR = Pattern.compile("[，,；;]");

    /**
     * 括号内带「可选」的片段，如 "（可选，默认 server-001）"
     */
    private static final Pattern OPTIONAL_BLOCK = Pattern.compile("[（(][^）)]*可选[^）)]*[）)]");

    /**
     * 默认值提示，如 "默认 server-001"
     */
    private static final Pattern DEFAULT_HINT = Pattern.compile("默认\\s*([A-Za-z0-9_.\\-]+)");

    public ToolParameter {
        allowedValues = allowedValues == null || allowedValues.isEmpty()
                ? List.of()
                : List.copyOf(allowedValues);
    }

    /**
     * 该参数能否在 inputMapping 里直接写字面量
     * <p>
     * Object / List 这类结构型参数写字面量必然拿不到结构，属于「能跑但结果错」，
     * 解析阶段要拒绝。
     */
    public boolean scalar() {
        if (type == null || type.isBlank()) {
            // 没声明类型时保持宽松：宁可放过，不要因为元数据缺失误伤合法计划
            return false;
        }
        String hint = type.trim();
        for (String scalarType : SCALAR_TYPES) {
            if (hint.startsWith(scalarType)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 归一化一个参数声明
     * <p>
     * 两种输入都支持：
     * <ul>
     *   <li>结构化 Map：{type: String, required: true, description: ..., example: ...}</li>
     *   <li>老写法字符串："String，服务器ID（可选，默认 server-001）"</li>
     * </ul>
     *
     * @param name 参数名
     * @param raw  Tool 元数据里声明的原始值
     */
    public static ToolParameter parse(String name, Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return fromMap(name, map);
        }
        return fromText(name, raw == null ? null : String.valueOf(raw));
    }

    private static ToolParameter fromMap(String name, Map<?, ?> map) {
        List<String> allowed = new ArrayList<>();
        Object allowedRaw = map.get("allowedValues");
        if (allowedRaw instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    allowed.add(String.valueOf(item));
                }
            }
        }
        return new ToolParameter(
                name,
                asText(map.get("type")),
                Boolean.TRUE.equals(map.get("required")),
                asText(map.get("description")),
                allowed,
                asText(map.get("example")));
    }

    /**
     * 解析 "类型，说明（可选，默认 xxx）" 这种历史写法
     * <p>
     * 拆分规则刻意保守：只认第一个分隔符前的类型词，
     * 其余原文保留进 description，不做语义猜测，避免把说明改坏。
     */
    private static ToolParameter fromText(String name, String text) {
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty()) {
            return new ToolParameter(name, "", true, "", List.of(), null);
        }

        String type = "";
        String rest = raw;
        Matcher separator = TYPE_SEPARATOR.matcher(raw);
        if (separator.find()) {
            type = raw.substring(0, separator.start()).trim();
            rest = raw.substring(separator.end()).trim();
        }

        boolean required = !OPTIONAL_BLOCK.matcher(raw).find() && !raw.contains("可选");

        String example = null;
        Matcher defaultMatcher = DEFAULT_HINT.matcher(raw);
        if (defaultMatcher.find()) {
            example = defaultMatcher.group(1);
        }

        String description = OPTIONAL_BLOCK.matcher(rest).replaceAll("").trim();
        return new ToolParameter(name, type, required, description, List.of(), example);
    }

    private static String asText(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
