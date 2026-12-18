package com.rpm.jejurun.agent.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.*;
import com.rpm.jejurun.agent.service.AgentService.ChatMessage;
import com.rpm.jejurun.agent.tools.AgentTool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Claude API (Messages API tool use). ANTHROPIC_API_KEY */
public class AnthropicChatModel implements ChatModel {

    private final AnthropicClient client;
    private final String model;
    private final long maxTokens;

    public AnthropicChatModel(AnthropicClient client, String model, long maxTokens) {
        this.client = client;
        this.model = model;
        this.maxTokens = maxTokens;
    }

    @Override public String name() { return "anthropic/" + model; }

    @Override
    public Conversation start(String systemPrompt, List<AgentTool> tools, List<ChatMessage> history) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(systemPrompt)
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build());
        tools.forEach(t -> params.addTool(toDefinition(t)));
        for (ChatMessage m : history) {
            if ("assistant".equals(m.role())) params.addAssistantMessage(m.content());
            else params.addUserMessage(m.content());
        }

        return new Conversation() {
            @Override
            public Reply next() {
                Message response = client.messages().create(params.build());
                params.addMessage(response);

                StopReason stop = response.stopReason().orElse(null);
                if (StopReason.REFUSAL.equals(stop)) {
                    return Reply.refusal();
                }
                StringBuilder text = new StringBuilder();
                List<ToolCall> calls = new ArrayList<>();
                for (ContentBlock block : response.content()) {
                    block.text().ifPresent(t -> text.append(t.text()));
                    if (StopReason.TOOL_USE.equals(stop)) {
                        block.toolUse().ifPresent(use -> {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> input = (Map<String, Object>) use._input().convert(Map.class);
                            calls.add(new ToolCall(use.id(), use.name(), input));
                        });
                    }
                }
                return new Reply(text.toString(), calls, false);
            }

            @Override
            public void addToolResults(List<ToolResult> results) {
                List<ContentBlockParam> blocks = results.stream()
                        .map(r -> ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
                                .toolUseId(r.call().id())
                                .content(r.content())
                                .isError(r.isError())
                                .build()))
                        .toList();
                params.addMessage(MessageParam.ofUserOfContentBlockParams(blocks));
            }

            @Override
            public void addUserMessage(String text) {
                params.addUserMessage(text);
            }
        };
    }

    private static Tool toDefinition(AgentTool tool) {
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
