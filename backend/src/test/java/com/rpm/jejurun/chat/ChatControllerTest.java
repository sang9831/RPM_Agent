package com.rpm.jejurun.chat;

import com.rpm.jejurun.agent.dto.AgentResult;
import com.rpm.jejurun.agent.service.AgentService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

/** /api/chat/stream이 도구 진행 이벤트를 순서대로 보내고 마지막에 결과를 보내는지 (#24) */
class ChatControllerTest {

    @Test
    @SuppressWarnings("unchecked")
    void 스트림은_도구_이벤트를_순서대로_보내고_마지막에_결과를_보낸다() throws Exception {
        AgentService agent = mock(AgentService.class);
        when(agent.run(anyList(), any(Consumer.class))).thenAnswer(inv -> {
            Consumer<String> onTool = inv.getArgument(1);
            onTool.accept("get_weather");
            onTool.accept("search_courses");
            return new AgentResult(AgentResult.Status.OK, "바다 코스예요.", List.of(), List.of(), java.util.Map.of(), List.of());
        });
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ChatController(agent)).build();

        MvcResult started = mvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messages\":[{\"role\":\"user\",\"content\":\"애월 5km\"}]}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        started.getAsyncResult(5_000);
        String body = started.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(body).containsSubsequence(
                "event:tool", "\"name\":\"get_weather\"",
                "event:tool", "\"name\":\"search_courses\"",
                "event:result", "\"status\":\"OK\"", "바다 코스예요.");
    }
}
