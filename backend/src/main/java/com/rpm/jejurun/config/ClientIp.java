package com.rpm.jejurun.config;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 반복 요청 제한(RateLimiter)에 쓸 사용자 IP (#35) */
public final class ClientIp {

    private static final Logger log = LoggerFactory.getLogger(ClientIp.class);

    private ClientIp() {}

    public static String of(HttpServletRequest req) {
        if (log.isDebugEnabled()) {
            log.debug("client-ip remote={} xff={} true-client-ip={} cf-connecting-ip={} x-real-ip={} uri={}",
                    req.getRemoteAddr(), req.getHeader("X-Forwarded-For"), req.getHeader("True-Client-IP"),
                    req.getHeader("CF-Connecting-IP"), req.getHeader("X-Real-IP"), req.getRequestURI());
        }
        return req.getRemoteAddr();
    }
}
