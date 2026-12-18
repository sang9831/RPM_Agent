package com.rpm.jejurun.chat;

import com.rpm.jejurun.agent.dto.AgentResult;
import com.rpm.jejurun.agent.service.AgentService;
import com.rpm.jejurun.agent.service.AgentService.ChatMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 화면은 대화 전체(텍스트)를 매번 보냅니다. 서버는 상태를 들고 있지 않습니다.
 * /api/chat은 결과만 한 번에, /api/chat/stream은 도구 진행 상황을 SSE로 보낸 뒤 결과를 보냅니다 (#24).
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    /** Caddy response_header_timeout(150s)과 맞춤 */
    private static final long STREAM_TIMEOUT_MS = 150_000;

    public record ChatRequest(@NotEmpty List<ChatMessage> messages) {}

    private final AgentService agent;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ChatController(AgentService agent) {
        this.agent = agent;
    }

    @PostMapping
    public AgentResult chat(@Valid @RequestBody ChatRequest request) {
        return agent.run(request.messages());
    }

    /**
     * 이벤트: 도구를 부를 때마다 {@code tool} ({"name": "get_weather"}), 마지막에 {@code result} (AgentResult).
     * 진행 문구("날씨 확인 중")는 화면이 도구 이름으로 정합니다.
     */
    @PostMapping(path = "/stream", produces = "text/event-stream")
    public SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        executor.execute(() -> {
            try {
                AgentResult result = agent.run(request.messages(), tool -> send(emitter, "tool", Map.of("name", tool)));
                emitter.send(SseEmitter.event().name("result").data(result));
                emitter.complete();
            } catch (Exception e) {
                // 화면이 연결을 끊었거나 예상 못 한 오류. AI 호출 실패는 AgentService가 ERROR 결과로 돌려줌
                log.warn("채팅 스트림 중단: {}", e.getMessage());
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    /** 진행 이벤트는 못 보내도(화면이 끊음) 추천 계산은 계속 */
    private static void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data));
        } catch (IOException | IllegalStateException e) {
            log.debug("진행 이벤트 보내기 실패: {}", e.getMessage());
        }
    }
}
