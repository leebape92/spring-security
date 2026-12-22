package com.example.demo.common;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/** 모든 화면의 Model 에 세션 유지 시간(초)을 넣는다. 헤더의 남은 시간 표시용. */
@ControllerAdvice
public class SessionInfoAdvice {

	@ModelAttribute("sessionTimeoutSeconds")
	public Integer sessionTimeoutSeconds(HttpServletRequest request) {
	    HttpSession session = request.getSession(false);   // 없으면 새로 만들지 않음

	    Integer timeoutSeconds = null;                      // 세션이 없으면 null → 헤더에 표시 안 함
	    if (session != null) {
	        timeoutSeconds = session.getMaxInactiveInterval();
	    }

	    return timeoutSeconds;
	}
}
