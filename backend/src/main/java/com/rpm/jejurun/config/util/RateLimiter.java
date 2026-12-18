package com.rpm.jejurun.config.util;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** 같은 IP가 정해진 시간 안에 max번까지만 하게 막음 (#34 신청, #93 로그인). 서버 메모리에만 있어 재시작하면 초기화됩니다. */
public class RateLimiter {

    private final int max;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> recent = new HashMap<>();

    public RateLimiter(int max, Duration window) {
        this(max, window, Clock.systemUTC());
    }

    public RateLimiter(int max, Duration window, Clock clock) {
        this.max = max;
        this.window = window;
        this.clock = clock;
    }

    /** 할 수 있으면 세고 true, 횟수를 넘으면 false */
    public synchronized boolean tryAcquire(String ip) {
        Instant now = clock.instant(), from = now.minus(window);
        recent.values().forEach(q -> { while (!q.isEmpty() && !q.peek().isAfter(from)) q.poll(); });
        recent.values().removeIf(Deque::isEmpty);
        Deque<Instant> mine = recent.computeIfAbsent(ip, k -> new ArrayDeque<>());
        if (mine.size() >= max) return false;
        mine.add(now);
        return true;
    }
}
