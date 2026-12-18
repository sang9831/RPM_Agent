package com.rpm.jejurun.config.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpTest {

    private MockHttpServletRequest request(String trueClientIp) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("172.71.124.161");
        if (trueClientIp != null) req.addHeader("True-Client-IP", trueClientIp);
        return req;
    }

    @Test
    void 헤더를_지정하면_그_헤더의_IP() {
        assertThat(ClientIp.of(request("223.194.230.103"), "True-Client-IP")).isEqualTo("223.194.230.103");
    }

    @Test
    void 헤더를_지정하지_않으면_보낸_헤더는_무시() {
        assertThat(ClientIp.of(request("203.0.113.50"), null)).isEqualTo("172.71.124.161");
        assertThat(ClientIp.of(request("203.0.113.50"), "")).isEqualTo("172.71.124.161");
    }

    @Test
    void 헤더가_없거나_비면_접속_주소() {
        assertThat(ClientIp.of(request(null), "True-Client-IP")).isEqualTo("172.71.124.161");
        assertThat(ClientIp.of(request(" "), "True-Client-IP")).isEqualTo("172.71.124.161");
    }
}
