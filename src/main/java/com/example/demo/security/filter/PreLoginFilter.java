package com.example.demo.security.filter;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * 로그인 처리(UsernamePasswordAuthenticationFilter) 직전에 실행되는 커스텀 필터.
 *
 * 주의: @Component 를 붙이면 안 된다.
 *  Filter 타입 빈은 Spring Boot 가 서블릿 컨테이너 필터로 자동 등록하는데,
 *  그 필터는 시큐리티 필터 체인 "뒤"에서 실행된다. POST /login 은 시큐리티 체인에서
 *  응답(redirect)이 끝나버리므로, 그렇게 등록된 필터에는 로그인 요청이 도달하지 않는다.
 *  → SecurityConfig 에서 new PreLoginFilter() 로 시큐리티 체인 안에만 등록한다.
 */
@Slf4j
public class PreLoginFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
    	log.info("request : {}", request);
        // 로그인 POST 요청에만 동작
        return !("/loginProc".equals(request.getServletPath()) && "POST".equalsIgnoreCase(request.getMethod()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        // 예: IP 체크, CAPTCHA 검증, 요청 로깅 등을 여기에 추가
        log.info("[PreLoginFilter] 로그인 시도 - IP : {}", request.getRemoteAddr());

        // 다음 필터로 전달 (바로 다음이 UsernamePasswordAuthenticationFilter)
        filterChain.doFilter(request, response);
    }
}
