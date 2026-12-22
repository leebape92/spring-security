package com.example.demo.security.filter;

import java.io.IOException;

import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import com.example.demo.login.service.LoginRateLimiter;
import com.example.demo.security.handler.LoginFailureHandlerCustom;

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
	
    private final LoginRateLimiter loginRateLimiter;

    public PreLoginFilter(LoginRateLimiter loginRateLimiter) {
        this.loginRateLimiter = loginRateLimiter;
    }
	
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
	    boolean isLoginPost = "/loginProc".equals(request.getServletPath()) && "POST".equalsIgnoreCase(request.getMethod());

	    log.info("isLoginPost={}, uri={}", isLoginPost, request.getRequestURI());
	    
	    return !isLoginPost;
	}

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String ip = request.getRemoteAddr();
        log.info("[PreLoginFilter] 로그인 시도 - IP : {}", ip);
        
        
        // 로그인 시도 검사
        if (!loginRateLimiter.tryAcquire(ip)) {
            reject(request, response, "로그인 시도가 너무 많습니다. 1분 후 다시 시도하세요.");
            return;
        }
        
        // 아이디, 비밀번호 검사
        String username = request.getParameter("username");
        String password = request.getParameter("password");
        if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
            reject(request, response, "아이디와 비밀번호를 입력하세요.");
            return;
        }
        
        // 다음 필터로 전달 (바로 다음이 UsernamePasswordAuthenticationFilter)
        filterChain.doFilter(request, response);
    }

    // 차단시 로그인화면에 로그인 시도가 너무 많습니다. 1분 후 다시 시도하세요. 출력
    private void reject(HttpServletRequest request, HttpServletResponse response, String message) throws IOException {
        request.getSession().setAttribute(LoginFailureHandlerCustom.LOGIN_ERROR_MESSAGE, message);
        response.sendRedirect(request.getContextPath() + "/loginSecurity");
    }
}
