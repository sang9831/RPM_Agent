package com.rpm.jejurun.external;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.function.Function;

/**
 * 외부 API 호출 공통 (#14): 타임아웃, 1회 재시도, 실패 로그.
 *  - 재시도: 연결 실패·시간 초과, HTTP 429·5xx (일시적인 문제)
 *  - 재시도 안 함: 그 밖의 4xx (키 오류 등은 다시 불러도 같음)
 *  - 로그에는 API 이름과 주소 경로만 남김 (쿼리에 서비스 키가 있어서)
 */
public final class ExternalHttp {

    private static final Logger log = LoggerFactory.getLogger(ExternalHttp.class);

    /** 공공데이터·카카오 같은 조회 API */
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(5);
    public static final int ATTEMPTS = 2;
    static final Duration BACKOFF = Duration.ofMillis(300);

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    private ExternalHttp() {}

    /** 응답 코드가 200이 아님 */
    public static class HttpStatusException extends IllegalStateException {
        private final int status;

        public HttpStatusException(int status, String body) {
            super("HTTP " + status + " " + shorten(body, 200));
            this.status = status;
        }

        public int status() { return status; }

        public boolean retryable() { return status == 429 || status >= 500; }
    }

    @FunctionalInterface
    public interface Call {
        String run() throws IOException, InterruptedException;
    }

    /** GET 요청. 헤더는 이름 → 값 */
    public static Function<URI, String> get(String apiName, Map<String, String> headers) {
        return uri -> retry(apiName, uri, ATTEMPTS, BACKOFF, true, () -> {
            HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(READ_TIMEOUT).GET();
            headers.forEach(b::header);
            return body(CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
        });
    }

    public static String body(HttpResponse<String> res) {
        if (res.statusCode() != 200) throw new HttpStatusException(res.statusCode(), res.body());
        return res.body();
    }

    /**
     * @param retryOnTimeout 시간 초과도 다시 할지. 오래 걸리는 AI 호출은 false (기다린 시간이 두 배가 되므로)
     */
    public static String retry(String apiName, URI uri, int attempts, Duration backoff, boolean retryOnTimeout, Call call) {
        String where = uri.getHost() + uri.getPath();
        RuntimeException last = null;
        for (int i = 1; i <= attempts; i++) {
            boolean retryable;
            try {
                return call.run();
            } catch (HttpStatusException e) {
                last = e;
                retryable = e.retryable();
            } catch (HttpTimeoutException e) {
                last = new IllegalStateException(apiName + " 시간 초과", e);
                retryable = retryOnTimeout;
            } catch (IOException e) {
                last = new IllegalStateException(apiName + " 연결 실패: " + e.getMessage(), e);
                retryable = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(apiName + " 호출 중단", e);
            }
            boolean again = retryable && i < attempts;
            log.warn("외부 API 실패 [{}] {} ({}/{}회){}: {}", apiName, where, i, attempts, again ? ", 다시 시도" : "",
                    last.getMessage());
            if (!again) break;
            sleep(backoff);
        }
        throw last;
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String shorten(String s, int max) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ");
        return t.substring(0, Math.min(max, t.length()));
    }
}
