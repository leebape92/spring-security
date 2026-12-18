package com.example.demo.security.handler;

import java.io.IOException;

import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import com.example.demo.login.service.LoginAttemptService;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class LoginFailureHandlerCustom implements AuthenticationFailureHandler {

    /** PageController 가 한 번 읽고 지우는 세션 키 */
    public static final String LOGIN_ERROR_MESSAGE = "loginErrorMessage";

    private final LoginAttemptService loginAttemptService;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException, ServletException {
        // 비밀번호가 틀린 경우만 횟수 증가
        if (exception instanceof BadCredentialsException) {
            loginAttemptService.loginFailed(request.getParameter("username").trim());
        }
    	
        log.info("[Login Failure] {}", exception.getClass().getSimpleName());
        request.getSession().setAttribute(LOGIN_ERROR_MESSAGE, resolveMessage(exception));
        response.sendRedirect(request.getContextPath() + "/loginSecurity");
    }
    
    private String resolveMessage(AuthenticationException exception) {
        // 참고: 아이디 없음/비밀번호 틀림을 구분해서 알려주면 아이디 존재 여부가 노출된다.
        //       실서비스에서는 두 경우 모두 "아이디 또는 비밀번호를 확인하세요" 처럼 같은 문구를 권장.
        if (exception instanceof UsernameNotFoundException) {
            return "아이디가 존재하지 않습니다.";
        } else if (exception instanceof BadCredentialsException) {
        	return "비밀번호가 틀립니다.";
        } else if (exception instanceof LockedException) { // 계정이 잠긴 상태로 정상 비밀번호를 입력했을때도 계정이 잠겨있다고 알려주기 위해 남겨둠
        	return "계정이 잠겨 있습니다.";
        } else if (exception instanceof DisabledException) {
        	return "계정이 비활성화 되어 있습니다.";
        } else if (exception instanceof AccountExpiredException) {
        	return "계정이 만료되었습니다.";
        } else if (exception instanceof CredentialsExpiredException) {
        	return "비밀번호가 만료되었습니다.";
        }
        return "로그인에 실패했습니다.";
    }
    
    
}
