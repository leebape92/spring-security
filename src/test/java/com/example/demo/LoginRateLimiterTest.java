package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.example.demo.login.service.LoginRateLimiter;

class LoginRateLimiterTest {

    @Test
    void 열한번째_시도는_차단된다() {
        LoginRateLimiter limiter = new LoginRateLimiter();

        for (int i = 1; i <= 10; i++) {
            assertTrue(limiter.tryAcquire("1.1.1.1"), i + "번째는 허용");
        }
        assertFalse(limiter.tryAcquire("1.1.1.1"));   // 11번째 차단
        assertTrue(limiter.tryAcquire("2.2.2.2"));    // 다른 IP는 영향 없음
    }
}
