package com.example.demo.login.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * IP별 로그인 시도 횟수 제한 (1분에 10회).
 * 메모리에 저장하므로 서버 재시작 시 초기화되고, 서버 여러 대 사이에는 공유되지 않는다.
 */
@Component
public class LoginRateLimiter {

    private static final int MAX_ATTEMPTS = 10;     // 허용 횟수
    private static final long WINDOW_MS = 60_000;   // 1분

    // 빈은 하나뿐이라 모든 요청이 같이 씀 → 동시성 안전한 Map
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    /**
     * 시도를 1회 기록하고, 허용 범위 안이면 true / 초과면 false.
     */
    public boolean tryAcquire(String ip) {
        long now = System.currentTimeMillis();
        Attempt attempt = attempts.compute(ip, (key, old) ->
                (old == null || now - old.startTime >= WINDOW_MS)
                        ? new Attempt(now)       // 처음이거나 1분 지남 → 1회부터
                        : old.increase());       // 1분 안 → +1
        boolean allowed = attempt.count <= MAX_ATTEMPTS;
        return allowed;
    }

    private static final class Attempt {
        private final long startTime;   // 1분 구간 시작 시각
        private int count = 1;

        Attempt(long startTime) { this.startTime = startTime; }

        Attempt increase() { count++; return this; }
    }
}