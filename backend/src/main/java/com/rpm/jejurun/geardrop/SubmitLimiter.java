package com.rpm.jejurun.geardrop;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** 같은 IP에서 짧은 시간에 반복 신청하는 것을 막음 (#34). 서버 메모리에만 있어 재시작하면 초기화됩니다. */
@Component
public class SubmitLimiter {

    static final int MAX = 5;
    static final Duration WINDOW = Duration.ofMinutes(10);

    private final Clock clock;
    private final Map<String, Deque<Instant>> recent = new HashMap<>();

    public SubmitLimiter() {
        this(Clock.systemUTC());
    }

    SubmitLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 신청할 수 있으면 세고 true, 10분에 5번을 넘으면 false */
    public synchronized boolean tryAcquire(String ip) {
        Instant now = clock.instant(), from = now.minus(WINDOW);
        recent.values().forEach(q -> { while (!q.isEmpty() && !q.peek().isAfter(from)) q.poll(); });
        recent.values().removeIf(Deque::isEmpty);
        Deque<Instant> mine = recent.computeIfAbsent(ip, k -> new ArrayDeque<>());
        if (mine.size() >= MAX) return false;
        mine.add(now);
        return true;
    }
}
