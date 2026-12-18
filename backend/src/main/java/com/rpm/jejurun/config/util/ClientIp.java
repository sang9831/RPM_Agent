package com.rpm.jejurun.config.util;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 반복 요청 제한(RateLimiter)에 쓸 사용자 IP (#35).
 * Render는 앞단 프록시가 요청마다 달라 getRemoteAddr()로는 같은 사람을 셀 수 없어서,
 * 프록시가 진짜 IP로 덮어써 주는 헤더를 CLIENT_IP_HEADER로 지정함 (Render: True-Client-IP).
 * 비우면 getRemoteAddr() (Docker/nginx 배포는 forward-headers-strategy가 처리)
 */
public final class ClientIp {

    private static final String HEADER = System.getenv("CLIENT_IP_HEADER");

    private ClientIp() {}

    public static String of(HttpServletRequest req) {
        return of(req, HEADER);
    }

    static String of(HttpServletRequest req, String header) {
        String ip = header == null || header.isBlank() ? null : req.getHeader(header);
        return ip == null || ip.isBlank() ? req.getRemoteAddr() : ip.trim();
    }
}
