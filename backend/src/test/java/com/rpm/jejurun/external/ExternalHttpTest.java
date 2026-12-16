package com.rpm.jejurun.external;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExternalHttpTest {

    private static final URI URI_ = URI.create("https://apis.example.kr/path?serviceKey=secret");

    /** 차례로 결과를 돌려주거나 예외를 던지는 호출 */
    private static class Script implements ExternalHttp.Call {
        final Deque<Object> steps = new ArrayDeque<>();
        int calls;

        Script then(Object step) { steps.add(step); return this; }

        @Override public String run() throws IOException {
            calls++;
            Object s = steps.poll();
            if (s instanceof IOException e) throw e;
            if (s instanceof RuntimeException e) throw e;
            return (String) s;
        }
    }

    private static String retry(Script s, boolean retryOnTimeout) {
        return ExternalHttp.retry("테스트 API", URI_, 2, Duration.ZERO, retryOnTimeout, s);
    }

    @Test
    void 일시적인_실패는_한_번_더_부른다() {
        Script timeout = new Script().then(new HttpTimeoutException("timed out")).then("ok");
        assertThat(retry(timeout, true)).isEqualTo("ok");
        assertThat(timeout.calls).isEqualTo(2);

        Script busy = new Script().then(new ExternalHttp.HttpStatusException(503, "busy")).then("ok");
        assertThat(retry(busy, true)).isEqualTo("ok");

        Script reset = new Script().then(new IOException("connection reset")).then("ok");
        assertThat(retry(reset, false)).isEqualTo("ok");   // 연결 실패는 AI 호출도 재시도
    }

    @Test
    void 키_오류나_AI_시간_초과는_다시_부르지_않는다() {
        Script keyError = new Script().then(new ExternalHttp.HttpStatusException(403, "SERVICE_KEY_IS_NOT_REGISTERED_ERROR"));
        assertThatThrownBy(() -> retry(keyError, true)).hasMessageContaining("HTTP 403");
        assertThat(keyError.calls).isEqualTo(1);

        Script slowModel = new Script().then(new HttpTimeoutException("timed out"));
        assertThatThrownBy(() -> retry(slowModel, false)).hasMessage("테스트 API 시간 초과");
        assertThat(slowModel.calls).isEqualTo(1);
    }

    @Test
    void 두_번_모두_실패하면_마지막_오류() {
        Script s = new Script().then(new ExternalHttp.HttpStatusException(500, "a")).then(new ExternalHttp.HttpStatusException(502, "b"));
        assertThatThrownBy(() -> retry(s, true)).hasMessageStartingWith("HTTP 502");
        assertThat(s.calls).isEqualTo(2);
    }
}
