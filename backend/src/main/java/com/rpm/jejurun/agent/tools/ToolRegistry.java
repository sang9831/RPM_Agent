package com.rpm.jejurun.agent.tools;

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

    /** 모델에 넘길 도구 목록 (형식 변환은 ChatModel 구현체가 함) */
    public List<AgentTool> all() {
        return List.copyOf(tools.values());
    }

    public Object execute(String name, Map<String, Object> input) {
        AgentTool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("알 수 없는 도구: " + name);
        }
        return tool.execute(input);
    }
}
