package com.example.demo.security.config;

import java.util.Set;

import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

import com.example.demo.login.service.LoginRateLimiter;
import com.example.demo.security.filter.PreLoginFilter;
import com.example.demo.security.handler.LoginFailureHandlerCustom;
import com.example.demo.security.handler.LoginSuccessHandlerCustom;

import lombok.RequiredArgsConstructor;

/*
 * Authentication : 인증 (누구인지 확인 - 로그인)
 * Authorization  : 인가 (무엇을 할 수 있는지 확인 - 권한)
 * permitAll()    : 인증 없이 접근 허용
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final LoginFailureHandlerCustom failureHandler;
    private final LoginSuccessHandlerCustom successHandler;
    private final LoginRateLimiter loginRateLimiter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
            // CSRF 보호 비활성화 (학습용 - Postman 테스트 편의. 실서비스에서는 활성화 필요)
            .csrf(csrf -> csrf.disable())

            // 위에서부터 순서대로 매칭되고, 처음 매칭된 규칙이 적용된다.
            // permitAll():접근허용
            .authorizeHttpRequests(auth -> auth
                // 정적 리소스 (/css/**, /js/**, /images/**, /webjars/**, favicon)
                .requestMatchers(PathRequest.toStaticResources().atCommonLocations()).permitAll()
                // [누구나] /:인덱스, /loginSecurity:로그인, /signup:회원가입, /notice:공지사항 / 오류·접근거부 페이지
                .requestMatchers("/", "/loginSecurity", "/signup", "/notice", "/error", "/access-denied").permitAll()
                // [누구나] 회원가입 API - POST 만 허용
                .requestMatchers(HttpMethod.POST, "/user/signup").permitAll()
                // [관리자] hasRole("ADMIN") 은 권한 문자열 "ROLE_ADMIN" 을 검사한다 (ROLE_ 접두사 자동)
                .requestMatchers("/admin/**", "/user/getUserList").hasRole("ADMIN")
                // [로그인 사용자] 그 외 모든 요청 (/mypage, /user/{id} ...)
                .anyRequest().authenticated()
            )

            // 인가 실패 처리
            //  - 로그인 안 한 사용자 → AuthenticationEntryPoint → 로그인 페이지로 redirect (formLogin 이 등록)
            //  - 로그인 했지만 권한 부족 → AccessDeniedHandler → 아래 페이지로 forward (403)
            .exceptionHandling(ex -> ex
                .accessDeniedPage("/access-denied")
            )

            // 로그인 전에 들어가려던 요청을 세션에 저장해 두었다가, 로그인 성공 후 그곳으로 보내는 기능
            .requestCache(cache -> cache
                .requestCache(pageRequestCache())
            )

            .formLogin(login -> login
                .loginPage("/loginSecurity")      // 로그인 페이지(미인증 사용자가 보호된 URL 접근 시 이곳으로 redirect)
                .loginProcessingUrl("/loginProc") // 로그인 프로세스 UsernamePasswordAuthenticationFilter 클래스가 가로챔
                // defaultSuccessUrl / failureUrl 은 내부적으로 success/failureHandler 를 교체하는 설정이라
                // 아래 커스텀 핸들러와 같이 쓰면 나중에 호출된 쪽만 적용된다 → 핸들러만 사용 (이동 경로는 핸들러 안에 있음)
                .successHandler(successHandler) // 로그인 성공 → 들어가려던 메뉴, 없으면 인덱스(/)
                .failureHandler(failureHandler) // 로그인 실패 → 세션에 메시지 저장 후 /loginSecurity
                .permitAll()                    // loginPage, loginProcessingUrl, 실패 URL 접근 허용
            )

            .logout(logout -> logout
                .logoutUrl("/logout") // 로그아웃 요청 URL (CSRF 비활성화 상태라 GET/POST 모두 처리됨)
                .invalidateHttpSession(true) // 기존 세션 무효화
                .deleteCookies("JSESSIONID") // 브라우저의 세션 쿠키 삭제
                // 성공 핸들러는 세션 무효화 "이후"에 실행되므로, 여기서 getSession() 은 새 세션을 만든다.
                // 그 새 세션에 메시지를 담아 로그인 화면에서 한 번 보여준다.
                .logoutSuccessHandler((request, response, authentication) -> {
                    request.getSession().setAttribute("logoutMessage", "로그아웃 되었습니다.");
                    response.sendRedirect(request.getContextPath() + "/loginSecurity");
                })
                .permitAll()
            )

            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED) // 기본값: 필요할 때만 세션 생성
                .invalidSessionUrl("/loginSecurity?invalid=true") // 서버가 모르는 세션 ID로 요청 시 이동 (타임아웃 또는 서버 재시작으로 세션이 사라진 경우. 둘은 구분 불가)
                .maximumSessions(1) // 한 계정당 동시 세션 최대 1개
                    .maxSessionsPreventsLogin(false) // false: 새 로그인 허용 + 기존 세션 만료 / true: 새 로그인 차단
                    .expiredUrl("/loginSecurity?expired=true") // 다른 곳 로그인으로 만료된 "기존" 세션이 다음 요청 시 이동
                    .sessionRegistry(sessionRegistry())
            )

            // 로그인 처리 필터 직전에 실행되는 커스텀 필터
            .addFilterBefore(new PreLoginFilter(loginRateLimiter), UsernamePasswordAuthenticationFilter.class)

            .build();
    }

    /**
     * "화면 이동" 요청만 저장하는 RequestCache.
     * 기본 설정은 브라우저가 몰래 보내는 요청도 저장해서, 로그인 후 그 URL 로 이동하는 문제가 있다.
     *  예) 크롬 개발자도구(F12)를 열면 /.well-known/appspecific/com.chrome.devtools.json 을 자동 요청
     * → GET 이면서 Accept 헤더에 text/html 이 있는 요청(주소창 입력, 링크 클릭)만 저장한다.
     *   (Accept 가 "모든 타입" 와일드카드뿐인 요청은 화면 이동으로 보지 않는다 - 개발자도구, fetch, 이미지 등)
     */
    private RequestCache pageRequestCache() {
    	// "Accept 헤더에 text/html이 있는 요청"을 고르는 조건
        MediaTypeRequestMatcher htmlRequest = new MediaTypeRequestMatcher(MediaType.TEXT_HTML);
        
        // 단, */* (아무거나) 는 판단에서 제외
        htmlRequest.setIgnoredMediaTypes(Set.of(MediaType.ALL));
        
        // 세션에 저장하는 기본 캐시를 만들고
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        
        // "GET 이면서(AND) ①②를 만족할 때만" 저장하도록 조건을 바꿈
        requestCache.setRequestMatcher(new AndRequestMatcher(
                request -> HttpMethod.GET.matches(request.getMethod()),
                htmlRequest
        ));
        return requestCache;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    // 세션 생성/소멸 이벤트를 Spring 이벤트로 발행 → SessionRegistry 가 소멸된 세션을 정리할 수 있다.
    // 없으면 로그아웃/타임아웃된 세션이 레지스트리에 남아 있어서,
    // maxSessionsPreventsLogin(true) 일 때 재로그인이 막히는 등 동시 세션 제어가 어긋난다.
    @Bean
    public static HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }
}
