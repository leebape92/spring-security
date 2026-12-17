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

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class LoginFailureHandlerCustom implements AuthenticationFailureHandler {

    /** PageController 가 한 번 읽고 지우는 세션 키 */
    public static final String LOGIN_ERROR_MESSAGE = "loginErrorMessage";

    @Override
    public void onAuthenticationFailure(HttpServletRequest request,
                                        HttpServletResponse response,
                                        AuthenticationException exception)
            throws IOException, ServletException {

        String errorMessage = "로그인에 실패했습니다.";

        // 참고: 아이디 없음/비밀번호 틀림을 구분해서 알려주면 아이디 존재 여부가 노출된다.
        //       실서비스에서는 두 경우 모두 "아이디 또는 비밀번호를 확인하세요" 처럼 같은 문구를 권장.
        if (exception instanceof UsernameNotFoundException) {
            errorMessage = "아이디가 존재하지 않습니다.";
        } else if (exception instanceof BadCredentialsException) {
            errorMessage = "비밀번호가 틀립니다.";
        } else if (exception instanceof LockedException) {
            errorMessage = "계정이 잠겨 있습니다.";
        } else if (exception instanceof DisabledException) {
            errorMessage = "계정이 비활성화 되어 있습니다.";
        } else if (exception instanceof AccountExpiredException) {
            errorMessage = "계정이 만료되었습니다.";
        } else if (exception instanceof CredentialsExpiredException) {
            errorMessage = "비밀번호가 만료되었습니다.";
        }

        log.info("[Login Failure] {}", errorMessage);

        // 세션에 메시지를 담고 redirect (PRG 패턴).
        // 기본 구현인 SimpleUrlAuthenticationFailureHandler 도 예외를 세션
        // (WebAttributes.AUTHENTICATION_EXCEPTION)에 저장한 뒤 redirect 하는 같은 방식이다.
        // FlashMap(RedirectAttributes)은 DispatcherServlet 밖인 시큐리티 필터에서는 바로 쓸 수 없다.
        request.getSession().setAttribute(LOGIN_ERROR_MESSAGE, errorMessage);
        response.sendRedirect(request.getContextPath() + "/loginSecurity");
    }
}
