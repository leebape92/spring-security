# 01. 서블릿 구조와 시큐리티 필터 체인

[← README](../README.md) · 다음: [02. 폼 로그인 흐름 →](02-login-flow.md)

요청 하나가 브라우저에서 컨트롤러까지 가는 길을 정리한 문서입니다. 이 프로젝트의 모든 기능(로그인, 차단, 세션)은 이 길 위 어딘가에 끼워 넣은 것이므로, 다른 문서를 읽기 전에 이 그림을 먼저 잡아 두면 좋습니다.

## 1. 큰 그림

```mermaid
flowchart LR
    B[브라우저] -->|HTTP 요청| T

    subgraph T[톰캣 - 서블릿 컨테이너]
        direction LR
        F1[서블릿 필터들] --> DFP[DelegatingFilterProxy]
        DFP -.위임.-> FCP
        DFP --> DS[DispatcherServlet]
    end

    subgraph S[스프링 컨테이너 - 빈]
        FCP[FilterChainProxy] --> SFC[SecurityFilterChain<br/>보안 필터 14개]
        DS --> C[Controller]
    end
```

| 단계 | 누가 | 하는 일 |
|---|---|---|
| 1 | 브라우저 | HTTP 요청을 보냅니다. |
| 2 | 톰캣 | 요청마다 `HttpServletRequest` / `HttpServletResponse` 객체를 새로 만들고, 서블릿 필터 체인을 실행합니다. |
| 3 | `DelegatingFilterProxy` (spring-web) | 톰캣에 등록된 서블릿 필터입니다. 스스로는 아무것도 하지 않고 스프링 빈 `FilterChainProxy`(`springSecurityFilterChain`)에 처리를 넘깁니다. |
| 4 | `FilterChainProxy` (spring-security) | 등록된 `SecurityFilterChain` 빈 목록 중 **요청과 맞는 첫 번째 체인**을 골라, 그 안의 보안 필터를 순서대로 실행합니다. |
| 5 | 보안 필터들 | 인증·인가 등을 처리합니다. 로그인 요청처럼 필터가 응답을 끝내면 여기서 멈춥니다. |
| 6 | `DispatcherServlet` | 보안 필터를 모두 통과하면 원래 서블릿 필터 체인으로 돌아와 `DispatcherServlet` → 컨트롤러로 요청이 전달됩니다. |

### 서블릿이란

- 서블릿은 "요청을 받아 응답을 만드는 자바 객체"이고, 톰캣이 만들고 관리합니다.
- 스프링 부트에서는 **서블릿이 `DispatcherServlet` 하나뿐**입니다. 모든 요청을 이 서블릿이 받아 `HandlerMapping` → `HandlerAdapter` → 컨트롤러 → `ViewResolver` 순으로 나눠 줍니다.
- 서블릿과 빈은 **하나만 만들어져 모든 요청(스레드)이 같이 씁니다.** 그래서 `LoginRateLimiter` 같은 빈의 필드는 `ConcurrentHashMap`처럼 동시에 접근해도 안전해야 합니다.
- 반대로 `HttpServletRequest` / `HttpServletResponse`는 요청마다 새로 만들어집니다.

### 필터와 인터셉터

| | 서블릿 필터 | 인터셉터 |
|---|---|---|
| 위치 | `DispatcherServlet` **앞** (톰캣 영역) | `DispatcherServlet` **뒤**, 컨트롤러 앞 (스프링 MVC 영역) |
| 등록 | `Filter` 빈, `addFilterBefore` 등 | `WebMvcConfigurer.addInterceptors` |
| 시큐리티 | 시큐리티는 필터로 동작 | - |

## 2. 이 프로젝트의 보안 필터 순서

TRACE 로그(`logging.level.org.springframework.security: TRACE`)로 확인한 실제 순서입니다. CSRF를 끈 상태라 `CsrfFilter`가 없습니다.

| 순서 | 필터 | 이 프로젝트에서의 역할 |
|---|---|---|
| 1 | `DisableEncodeUrlFilter` | URL에 세션 ID가 붙지 않게 함 |
| 2 | `WebAsyncManagerIntegrationFilter` | 비동기 요청에도 `SecurityContext` 전달 |
| 3 | `SecurityContextHolderFilter` | 세션의 `SPRING_SECURITY_CONTEXT`를 읽어 `SecurityContextHolder`에 넣음 |
| 4 | `HeaderWriterFilter` | 보안 응답 헤더 추가 |
| 5 | `LogoutFilter` | `/logout` 처리 |
| 6 | **`PreLoginFilter`** (직접 만듦) | `POST /loginProc`만: IP 시도 횟수 제한, 빈 값 검사 → [04](04-login-protection.md) |
| 7 | `UsernamePasswordAuthenticationFilter` | `POST /loginProc` 가로채서 로그인 처리 → [02](02-login-flow.md) |
| 8 | `ConcurrentSessionFilter` | 다른 곳 로그인으로 만료된 세션이면 `expiredUrl`로 이동 → [05](05-session.md) |
| 9 | `RequestCacheAwareFilter` | 저장해 둔 요청 복원 |
| 10 | `SecurityContextHolderAwareRequestFilter` | `request.isUserInRole()` 등 지원 |
| 11 | `AnonymousAuthenticationFilter` | 로그인 안 했으면 익명 사용자 토큰을 넣음 |
| 12 | `SessionManagementFilter` | 모르는 세션 ID면 `invalidSessionUrl`로 이동 |
| 13 | `ExceptionTranslationFilter` | 아래 필터의 인가 예외를 받아 로그인 화면 이동 / 403 처리, **요청 저장(RequestCache)** |
| 14 | `AuthorizationFilter` | `authorizeHttpRequests` 규칙 검사 (permitAll, hasRole 등) |

> 6번 `PreLoginFilter`는 `addFilterBefore(..., UsernamePasswordAuthenticationFilter.class)`로 7번 바로 앞에 끼워 넣었습니다.

### 로그인 안 한 사용자가 `/mypage`에 들어가면

```
GET /mypage
 → ... AnonymousAuthenticationFilter: 익명 사용자로 설정
 → AuthorizationFilter: anyRequest().authenticated() 위반 → 예외
 → ExceptionTranslationFilter: 요청을 세션에 저장(RequestCache) → 로그인 화면으로 redirect
```

여기서 저장한 요청을 로그인 성공 후 꺼내 쓰는 것이 [02. 성공 흐름](02-login-flow.md#3-성공-흐름)이고, 저장 조건을 바꾼 것이 [03. pageRequestCache](03-security-config.md#4-requestcache--pagerequestcache)입니다.

## 3. 컨트롤러 예외 처리 흐름 (`@RestControllerAdvice`)

시큐리티 필터가 아니라 `DispatcherServlet` 안에서 일어나는 예외 처리입니다. 이 프로젝트에서는 `UserApiExceptionHandler`가 `UserController` 전용으로 동작합니다.

```
1. 요청 → DispatcherServlet
2. HandlerMapping → UserController.signup() 실행
3. 실행 중 예외 발생 (예: DuplicateUsernameException)
4. 컨트롤러에서 try/catch 하지 않았으므로 DispatcherServlet이 잡음
5. HandlerExceptionResolver 체인 실행
   (ExceptionHandlerExceptionResolver → ResponseStatusExceptionResolver → DefaultHandlerExceptionResolver)
6. ExceptionHandlerExceptionResolver가 @ExceptionHandler 메서드 중 예외 타입에 맞는 것을 찾음
   → UserApiExceptionHandler.handleDuplicate()
7. ResponseEntity 반환 → 409 + JSON 본문
```

| 예외 | 응답 |
|---|---|
| `MethodArgumentNotValidException` (`@Valid` 실패) | 400, 필드별 메시지 |
| `IllegalArgumentException` (비밀번호 확인 불일치) | 400 |
| `DuplicateUsernameException`, `DataIntegrityViolationException` | 409 |
| `UserNotFoundException` | 404 |

> 시큐리티 필터에서 난 예외는 `DispatcherServlet`보다 앞이라 여기로 오지 않습니다. 그래서 로그인 실패는 `@ExceptionHandler`가 아니라 `failureHandler`로 처리합니다.

## 4. 직접 확인해 보기

```yaml
# application-local.yml
logging:
  level:
    org.springframework.security: DEBUG   # 더 자세히: TRACE
```

- `DEBUG`: `Securing GET /mypage`, `Redirecting to ...` 같은 요청 단위 로그
- `TRACE`: `Invoking PreLoginFilter (6/14)`처럼 필터 하나하나 실행 로그

## 관련 문서

- [02. 폼 로그인 흐름](02-login-flow.md): 7번 필터 안에서 일어나는 일
- [04. 로그인 보호](04-login-protection.md): 6번 필터를 직접 만든 이유
- [06. 에러 해결 기록](06-troubleshooting.md#3-preloginfilter가-실행되지-않음): 필터를 `@Component`로 만들면 안 되는 이유
