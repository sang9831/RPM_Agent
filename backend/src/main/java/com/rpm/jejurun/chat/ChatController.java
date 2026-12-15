package com.rpm.jejurun.chat;

import com.rpm.jejurun.agent.AgentResult;
import com.rpm.jejurun.agent.AgentService;
import com.rpm.jejurun.agent.AgentService.ChatMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 화면은 대화 전체(텍스트)를 매번 보냅니다. 서버는 상태를 들고 있지 않습니다.
 * TODO: 진행 상황("날씨 확인 중")을 SSE로 스트리밍
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    public record ChatRequest(@NotEmpty List<ChatMessage> messages) {}

    private final AgentService agent;

    public ChatController(AgentService agent) {
        this.agent = agent;
    }

    @PostMapping
    public AgentResult chat(@Valid @RequestBody ChatRequest request) {
        return agent.run(request.messages());
    }
}
