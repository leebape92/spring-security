package com.example.demo.security.handler;

import java.io.IOException;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import com.example.demo.login.service.LoginAttemptService;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * 로그인 성공 처리.
 * SavedRequestAwareAuthenticationSuccessHandler 를 상속해서,
 * 로그인 전에 들어가려던 메뉴(예: /mypage)가 있으면 그곳으로, 없으면 인덱스(/)로 보낸다.
 *  - 비로그인 상태로 /mypage 접근 → 시큐리티가 요청을 세션(RequestCache)에 저장하고 로그인 페이지로 이동
 *  - 로그인 성공 → 저장된 요청을 꺼내 /mypage 로 redirect
 */
@Slf4j
@Component
public class LoginSuccessHandlerCustom extends SavedRequestAwareAuthenticationSuccessHandler {

	private final LoginAttemptService loginAttemptService;
    
    public LoginSuccessHandlerCustom(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
        setDefaultTargetUrl("/"); // 저장된 요청이 없을 때 이동할 곳
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication)
            throws IOException, ServletException {
    	
    	loginAttemptService.loginSucceeded(authentication.getName());   //
    	log.info("request:::{}",request);
    	log.info("response:::{}",response);
    	log.info("authentication:::{}",authentication);
        log.info("[Login Success] username : {}, authorities : {}", authentication.getName(), authentication.getAuthorities());
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
