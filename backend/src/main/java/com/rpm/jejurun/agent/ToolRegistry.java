package com.rpm.jejurun.agent;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ToolRegistry {

    private final Map<String, AgentTool> tools;

    public ToolRegistry(List<AgentTool> tools) {
        this.tools = tools.stream().collect(Collectors.toMap(AgentTool::name, Function.identity()));
    }

    /** Claude API에 넘길 도구 정의 */
    public List<Tool> definitions() {
        return tools.values().stream().map(this::toDefinition).toList();
    }

    public Object execute(String name, Map<String, Object> input) {
        AgentTool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("알 수 없는 도구: " + name);
        }
        return tool.execute(input);
    }

    private Tool toDefinition(AgentTool tool) {
        Tool.InputSchema.Properties.Builder props = Tool.InputSchema.Properties.builder();
        tool.properties().forEach((k, v) -> props.putAdditionalProperty(k, JsonValue.from(v)));
        return Tool.builder()
                .name(tool.name())
                .description(tool.description())
                .inputSchema(Tool.InputSchema.builder()
                        .properties(props.build())
                        .required(tool.required())
                        .build())
                .build();
    }
}
