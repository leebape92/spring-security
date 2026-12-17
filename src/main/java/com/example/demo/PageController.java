package com.example.demo;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import com.example.demo.security.authentication.UserDetailsCustom;
import com.example.demo.security.handler.LoginFailureHandlerCustom;
import com.example.demo.user.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

/**
 * 화면 컨트롤러. 각 URL 의 접근 권한은 SecurityConfig 의 authorizeHttpRequests 에서 정한다.
 *  - 누구나       : /, /loginSecurity, /signup, /notice, /access-denied
 *  - 로그인 사용자 : /mypage
 *  - 관리자       : /admin
 */
@Controller
@RequiredArgsConstructor
public class PageController {

    private final UserService userService;

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @GetMapping("/loginSecurity")
    public String loginPage(HttpServletRequest request, Model model) {
        if (isLoggedIn()) {
            return "redirect:/";
        }

        // 세션에 담긴 1회성 메시지(실패/로그아웃)를 꺼내서 모델로 옮기고 세션에서는 지운다.
        moveOnceFromSession(request, model, LoginFailureHandlerCustom.LOGIN_ERROR_MESSAGE);
        moveOnceFromSession(request, model, "logoutMessage");

        return "login/loginSecurity";
    }

    @GetMapping("/signup")
    public String signupPage() {
        if (isLoggedIn()) {
            return "redirect:/";
        }
        return "signup/signup";
    }

    /** 누구나 */
    @GetMapping("/notice")
    public String noticePage() {
        return "notice/notice";
    }

    /** 로그인 사용자 */
    @GetMapping("/mypage")
    public String myPage(@AuthenticationPrincipal UserDetailsCustom user, HttpSession session, Model model) {
        model.addAttribute("user", user.getUserEntity());
        model.addAttribute("sessionTimeoutSeconds", session.getMaxInactiveInterval());
        return "mypage/mypage";
    }

    /** 관리자 (ROLE_ADMIN) */
    @GetMapping("/admin")
    public String adminPage(Model model) {
        model.addAttribute("users", userService.getUserList());
        return "admin/admin";
    }

    /**
     * 로그인은 했지만 권한이 부족할 때 시큐리티가 forward 하는 페이지.
     * GET 외의 요청(POST 등)도 forward 되므로 @RequestMapping 으로 모든 메서드를 받는다.
     */
    @RequestMapping("/access-denied")
    public String accessDenied(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return "error/access-denied";
    }

    private boolean isLoggedIn() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    private void moveOnceFromSession(HttpServletRequest request, Model model, String key) {
        // getSession(false): 세션이 없으면 새로 만들지 않는다 (로그인 화면 조회만으로 세션이 생기지 않게)
        HttpSession session = request.getSession(false);
        if (session == null) {
            return;
        }
        Object value = session.getAttribute(key);
        if (value != null) {
            model.addAttribute(key, value);
            session.removeAttribute(key);
        }
    }
}
