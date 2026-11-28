package com.example.miniaagent.loop;

import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.planner.port.ToolParameter;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把能力目录翻译成 OpenAI {@code tools} 声明
 * <p>
 * 这是循环模式与计划模式的第一处本质差异：计划模式把目录渲染成<b>提示词文本</b>，
 * 让模型照着描述写 JSON 计划；循环模式把目录渲染成<b>结构化 schema</b>，
 * 由端点的工具调用机制约束模型输出——参数类型、必填项、枚举值不再靠模型自觉。
 * <p>
 * 只搬描述性字段与参数契约，不暴露任何 Tool 实现（AP-016：Planner 不接触 Tool 实例）。
 * 这里的「Planner」换成了模型本身，约束不变。
 */
final class LoopToolSchemas {

    private LoopToolSchemas() {
    }

    /**
     * 构建 tools 数组
     *
     * @param actions 能力目录
     * @return OpenAI tools 声明；目录为空时返回空列表
     */
    static List<Map<String, Object>> build(List<ActionDescriptor> actions) {
        if (actions == null || actions.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> tools = new ArrayList<>(actions.size());
        for (ActionDescriptor action : actions) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", action.action());
            function.put("description", describe(action));
            function.put("parameters", parameters(action));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", "function");
            item.put("function", function);
            tools.add(item);
        }
        return tools;
    }

    /**
     * 描述合成一句话，但保留「何时用 / 何时不用」——它们才是同类工具的分辨依据
     */
    private static String describe(ActionDescriptor action) {
        StringBuilder text = new StringBuilder();
        text.append(StringUtils.hasText(action.description()) ? action.description() : action.action());
        if (StringUtils.hasText(action.whenToUse())) {
            text.append(" 何时用：").append(action.whenToUse());
        }
        if (StringUtils.hasText(action.whenNotToUse())) {
            text.append(" 何时不用：").append(action.whenNotToUse());
        }
        return text.toString();
    }

    private static Map<String, Object> parameters(ActionDescriptor action) {
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();

        for (ToolParameter param : action.inputParams().values()) {
            Map<String, Object> property = new LinkedHashMap<>();
            property.put("type", jsonType(param.type()));

            StringBuilder description = new StringBuilder();
            if (StringUtils.hasText(param.description())) {
                description.append(param.description());
            }
            if (!param.allowedValues().isEmpty()) {
                property.put("enum", param.allowedValues());
            }
            if (StringUtils.hasText(param.example())) {
                description.append("（示例：").append(param.example()).append("）");
            }
            if (!description.isEmpty()) {
                property.put("description", description.toString());
            }

            properties.put(param.name(), property);
            if (param.required()) {
                required.add(param.name());
            }
        }

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        // 空 required 数组不如不传：部分端点会校验成「所有字段都必填」的反面
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        return schema;
    }

    /**
     * 参数类型映射
     * <p>
     * Tool 侧写的是 "String，服务器ID" 这种人话，类型词可能是中文说明的一部分；
     * 只按前缀识别，认不出来就当字符串——宁可放宽类型，也不要生成端点不接受的 schema。
     */
    private static String jsonType(String type) {
        if (!StringUtils.hasText(type)) {
            return "string";
        }
        String hint = type.trim().toLowerCase(Locale.ROOT);
        if (hint.startsWith("int") || hint.startsWith("long") || hint.startsWith("short")) {
            return "integer";
        }
        if (hint.startsWith("double") || hint.startsWith("float") || hint.startsWith("number")
                || hint.startsWith("bigdecimal")) {
            return "number";
        }
        if (hint.startsWith("bool")) {
            return "boolean";
        }
        if (hint.startsWith("list") || hint.startsWith("array") || hint.startsWith("set")) {
            return "array";
        }
        if (hint.startsWith("object") || hint.startsWith("map")) {
            return "object";
        }
        return "string";
    }
}
