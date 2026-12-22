# 03. SecurityConfig 설정 설명

[← 02. 폼 로그인 흐름](02-login-flow.md) · [README](../README.md) · 다음: [04. 로그인 보호 →](04-login-protection.md)

[`SecurityConfig.java`](../src/main/java/com/example/demo/security/config/SecurityConfig.java)의 설정을 블록 단위로 설명합니다. 각 설정이 [01. 필터 체인](01-servlet-and-filter-chain.md#2-이-프로젝트의-보안-필터-순서)의 어느 필터에 영향을 주는지 함께 적었습니다.

## 1. 의존성 (생성자 주입)

```java
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {
    private final LoginFailureHandlerCustom failureHandler;
    private final LoginSuccessHandlerCustom successHandler;
    private final LoginRateLimiter loginRateLimiter;
```

- 핸들러를 `@Component` 빈으로 만들고 주입받습니다.
- 이 의존성 때문에 순환 참조가 생길 뻔했습니다 → [04. LoginAttemptService를 따로 만든 이유](04-login-protection.md#5-loginattemptservice를-따로-만든-이유-순환-참조)

## 2. URL 권한 (`authorizeHttpRequests`) → `AuthorizationFilter`

위에서부터 순서대로 비교하고 **처음 맞는 규칙**이 적용됩니다.

| 규칙 | 대상 |
|---|---|
| `permitAll()` | 정적 리소스(`/css/**`, `/js/**` 등), `/`, `/loginSecurity`, `/signup`, `/notice`, `/error`, `/access-denied` |
| `permitAll()` | `POST /user/signup` (회원가입 API, POST만) |
| `hasRole("ADMIN")` | `/admin/**`, `/user/getUserList` (`ROLE_` 접두사는 자동으로 붙음 → `ROLE_ADMIN` 검사) |
| `authenticated()` | 그 외 전부 (`/mypage`, `/user/{id}` ...) |

> 관리자 기능을 `admin` 패키지(`AdminController`, `@RequestMapping("/admin")`)로 따로 만든 이유도 이 규칙 때문입니다. `/admin/**` 아래에 두기만 하면 권한 검사가 자동으로 적용됩니다.

- `authentication`(인증): 누구인가?
- `authorization`(인가): 무엇을 할 수 있는가?

## 3. 인가 실패 처리 (`exceptionHandling`) → `ExceptionTranslationFilter`

```java
.exceptionHandling(ex -> ex.accessDeniedPage("/access-denied"))
```

| 상황 | 처리 |
|---|---|
| 로그인 안 함 | `AuthenticationEntryPoint` → 로그인 페이지로 redirect (`formLogin`이 등록) |
| 로그인했지만 권한 부족 | `AccessDeniedHandler` → `/access-denied`로 **forward** (403) |

`/access-denied`는 forward라서 POST 요청도 그대로 들어옵니다. 그래서 `PageController`에서 `@GetMapping`이 아니라 `@RequestMapping`으로 받습니다.

## 4. RequestCache — `pageRequestCache()`

```java
.requestCache(cache -> cache.requestCache(pageRequestCache()))
```

### 원래 기능

로그인 안 한 사용자가 막힌 페이지에 들어가면, `ExceptionTranslationFilter`가 그 요청을 세션에 저장합니다. 로그인 성공 후 `SavedRequestAwareAuthenticationSuccessHandler`가 저장된 주소로 보냅니다.

```
GET /mypage (로그인 안 함)
 → AuthorizationFilter: 거부
 → ExceptionTranslationFilter: requestCache.saveRequest() → 세션에 "/mypage" 저장
 → 로그인 화면으로 redirect
 ... 로그인 성공 ...
 → LoginSuccessHandlerCustom → 저장된 "/mypage"로 redirect (주소 끝에 ?continue)
```

### 문제: 브라우저가 몰래 보내는 요청도 저장됨

개발자도구(F12)를 열면 크롬이 `/.well-known/appspecific/com.chrome.devtools.json`을 혼자 요청합니다. 이 주소도 `anyRequest().authenticated()`에 걸려 저장되고, `/mypage`보다 나중에 오면 저장값을 덮어씁니다. 그러면 로그인 후 404(Whitelabel Error Page)로 갑니다 → [06. 에러 기록](06-troubleshooting.md#1-개발자도구를-연-채-로그인하면-404)

### 해결: 화면 이동 요청만 저장

```java
private RequestCache pageRequestCache() {
    // ① Accept 헤더에 text/html 이 있는 요청
    MediaTypeRequestMatcher htmlRequest = new MediaTypeRequestMatcher(MediaType.TEXT_HTML);
    // ② 단, */* (아무거나) 는 판단에서 제외
    htmlRequest.setIgnoredMediaTypes(Set.of(MediaType.ALL));

    // ③ 저장 위치는 기본과 같은 세션
    HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
    // ④ GET 이면서(AND) ①②를 만족할 때만 저장
    requestCache.setRequestMatcher(new AndRequestMatcher(
            request -> HttpMethod.GET.matches(request.getMethod()),
            htmlRequest
    ));
    return requestCache;
}
```

- **②가 핵심입니다.** 이 줄이 없으면 `*/*`도 `text/html`과 "호환된다"고 판단해서 전부 저장됩니다.
- **GET만 저장하는 이유**: 로그인 후 redirect는 항상 GET입니다. POST(예: 삭제)를 저장해 봐야 재현할 수 없고 위험합니다.
- 저장 조건만 바꾼 것이라, 꺼내 쓰는 성공 핸들러는 손대지 않아도 같은 세션 키(`SPRING_SECURITY_SAVED_REQUEST`)를 읽습니다.

| 요청 | Accept | ①만 있을 때 | ①+② |
|---|---|---|---|
| 주소창 입력, 링크 클릭 | `text/html,...,*/*;q=0.8` | 저장 | **저장** |
| 개발자도구 자동 요청 | `*/*` | 저장 | **저장 안 함** |
| Accept 헤더 없음 | (`*/*`로 간주) | 저장 | **저장 안 함** |
| `fetch` / `$.ajax` (JSON) | `application/json` 또는 `*/*` | 경우에 따라 | **저장 안 함** |

## 5. 폼 로그인 (`formLogin`) → `UsernamePasswordAuthenticationFilter`

```java
.formLogin(login -> login
    .loginPage("/loginSecurity")       // 미인증 사용자를 보낼 로그인 화면
    .loginProcessingUrl("/loginProc")  // 이 POST 를 UsernamePasswordAuthenticationFilter 가 가로챔
    .successHandler(successHandler)
    .failureHandler(failureHandler)
    .permitAll())
```

- 로그인 폼의 `action`은 `/loginProc`, 입력 이름은 `username` / `password`(필터 기본값)입니다.
- `defaultSuccessUrl` / `failureUrl`은 내부적으로 성공·실패 핸들러를 바꾸는 설정입니다. 커스텀 핸들러와 같이 쓰면 나중에 호출된 쪽만 적용되므로, 핸들러만 쓰고 이동 경로는 핸들러 안에 둡니다.

## 6. 로그아웃 (`logout`) → `LogoutFilter`

```java
.logout(logout -> logout
    .logoutUrl("/logout")
    .invalidateHttpSession(true)     // 세션 무효화
    .deleteCookies("JSESSIONID")     // 세션 쿠키 삭제
    .logoutSuccessHandler((request, response, authentication) -> {
        request.getSession().setAttribute("logoutMessage", "로그아웃 되었습니다.");
        response.sendRedirect(request.getContextPath() + "/loginSecurity");
    }))
```

성공 핸들러는 세션을 무효화한 **뒤**에 실행되므로, 여기서 `getSession()`은 새 세션을 만듭니다. 그 새 세션에 메시지를 담아 로그인 화면에서 한 번 보여 줍니다.

## 7. 세션 관리 (`sessionManagement`)

```java
.sessionManagement(session -> session
    .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
    .invalidSessionUrl("/loginSecurity?invalid=true")
    .maximumSessions(1)
        .maxSessionsPreventsLogin(false)
        .expiredUrl("/loginSecurity?expired=true")
        .sessionRegistry(sessionRegistry()))
```

자세한 동작은 [05. 세션 관리](05-session.md)에 있습니다.

## 8. 커스텀 필터 등록 (`addFilterBefore`)

```java
.addFilterBefore(new PreLoginFilter(loginRateLimiter), UsernamePasswordAuthenticationFilter.class)
```

- 로그인 로직은 그대로 두고, **로그인 시도 전** 추가 검증을 끼워 넣는 설정입니다.
- `new`로 만드는 이유: `@Component`로 만들면 스프링 부트가 서블릿 필터로도 한 번 더 등록합니다 → [06. 에러 기록](06-troubleshooting.md#3-preloginfilter가-실행되지-않음)
- `new`로 만들면 스프링이 주입해 주지 않으므로, 필요한 빈(`LoginRateLimiter`)은 `SecurityConfig`가 주입받아 생성자로 넘깁니다.

## 9. 빈

| 빈 | 이유 |
|---|---|
| `PasswordEncoder` (`BCryptPasswordEncoder`) | 회원가입 시 해시 저장, 로그인 시 `matches()` 비교 |
| `SessionRegistry` (`SessionRegistryImpl`) | 사용자별 세션 목록 관리 (동시 세션 제한에 사용) |
| `HttpSessionEventPublisher` (`static`) | 세션 생성/소멸을 스프링 이벤트로 발행 → 레지스트리가 소멸된 세션을 정리. 없으면 로그아웃·타임아웃된 세션이 레지스트리에 남음 |

## 10. CSRF

```java
.csrf(csrf -> csrf.disable())   // 학습용 - Postman 테스트 편의
```

현재는 꺼져 있습니다. 켤 때 할 일:

1. `csrf.disable()` 줄을 지웁니다.
2. Thymeleaf `th:action`을 쓰는 폼은 토큰이 자동으로 들어가므로 수정할 필요가 없습니다.
3. AJAX(회원가입 `signup.js`)는 토큰을 헤더로 보내야 합니다.

```html
<!-- signup.html <head> -->
<meta name="_csrf" th:content="${_csrf.token}">
<meta name="_csrf_header" th:content="${_csrf.headerName}">
```

```javascript
// signup.js $.ajax 옵션
headers: { [$('meta[name="_csrf_header"]').attr('content')]: $('meta[name="_csrf"]').attr('content') },
```

4. 켜면 로그아웃은 POST만 처리됩니다. 헤더의 로그아웃 버튼은 이미 `th:action` POST 폼이라 그대로 동작합니다.

## 관련 문서

- [01. 필터 체인](01-servlet-and-filter-chain.md): 각 설정이 만드는 필터의 순서
- [05. 세션 관리](05-session.md): 7번 설정의 동작과 화면 타이머
