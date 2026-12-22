# 02. 폼 로그인 흐름 (프레임워크 소스 따라가기)

[← 01. 서블릿과 필터 체인](01-servlet-and-filter-chain.md) · [README](../README.md) · 다음: [03. SecurityConfig 설정 →](03-security-config.md)

> 최소한 **내가 오버라이딩한 메서드와 직접 만든 클래스**가 언제, 누구에게 호출되는지는 알아야 한다고 생각해서 정리했습니다.
> 소스는 이클립스에서 `Ctrl + 클릭`(또는 `Ctrl + 마우스오버 → Open Implementation`)으로 따라갔습니다.

## 1. 한눈에 보기

```mermaid
sequenceDiagram
    autonumber
    participant B as 브라우저
    participant P as PreLoginFilter
    participant A as AbstractAuthenticationProcessingFilter<br/>(UsernamePasswordAuthenticationFilter)
    participant M as ProviderManager
    participant C as AuthenticationProviderCustom
    participant U as UserDetailsServiceCustom
    participant H as Success / Failure Handler

    B->>P: POST /loginProc (username, password)
    P->>A: 시도 횟수·빈 값 통과 시 chain.doFilter
    A->>A: doFilter() → attemptAuthentication()
    A->>M: getAuthenticationManager().authenticate(미인증 토큰)
    M->>C: supports(UsernamePasswordAuthenticationToken.class)?
    C-->>M: true
    M->>C: authenticate(토큰)
    C->>U: loadUserByUsername(username)
    U-->>C: UserDetailsCustom
    C->>C: 잠금 → 비밀번호 → 활성화 검사
    C-->>M: 인증 완료 토큰 (또는 예외)
    M-->>A: result
    alt 성공
        A->>H: successfulAuthentication() → LoginSuccessHandlerCustom
    else AuthenticationException
        A->>H: unsuccessfulAuthentication() → LoginFailureHandlerCustom
    end
    H-->>B: redirect
```

`POST /loginProc`를 가로채는 이유는 `SecurityConfig`의 `.loginProcessingUrl("/loginProc")` 설정 때문입니다. 이 설정이 없으면 기본값 `POST /login`을 가로챕니다.

## 2. 단계별 소스

### 2-1. 부모 `AbstractAuthenticationProcessingFilter.doFilter()`

`UsernamePasswordAuthenticationFilter extends AbstractAuthenticationProcessingFilter`입니다. `doFilter()`는 부모에 있고, 실제 인증 부분만 자식이 구현합니다(템플릿 메서드 패턴).

```java
// 부모 doFilter (요약)
if (!requiresAuthentication(request, response)) {   // POST /loginProc 가 아니면
    chain.doFilter(request, response);               // 그냥 다음 필터로
    return;
}
try {
    // ② 자식에게 인증을 맡김 → UsernamePasswordAuthenticationFilter 로 내려감
    Authentication authenticationResult = attemptAuthentication(request, response);
    this.sessionStrategy.onAuthentication(authenticationResult, request, response); // 세션 고정 보호, 동시 세션 등록
    successfulAuthentication(request, response, chain, authenticationResult);
}
catch (AuthenticationException ex) {
    unsuccessfulAuthentication(request, response, ex);
}
```

`attemptAuthentication()`은 자식이 **오버라이드**했기 때문에, 부모 코드에서 호출해도 실제로는 자식 메서드가 실행됩니다.

> 로그인 요청은 여기서 응답(redirect)이 끝나므로 `chain.doFilter`로 다음 필터나 컨트롤러로 가지 않습니다.

### 2-2. 자식 `UsernamePasswordAuthenticationFilter.attemptAuthentication()`

```java
if (this.postOnly && !request.getMethod().equals("POST")) {           // (a) POST만 허용
    throw new AuthenticationServiceException("Authentication method not supported: " + request.getMethod());
}
String username = obtainUsername(request);                            // (b) 파라미터 "username"
username = (username != null) ? username.trim() : "";
String password = obtainPassword(request);                            //     파라미터 "password"
password = (password != null) ? password : "";

UsernamePasswordAuthenticationToken authRequest =
        UsernamePasswordAuthenticationToken.unauthenticated(username, password);  // (c) 미인증 토큰 생성

setDetails(request, authRequest);                                     // (d) 접속 IP, 세션 ID → WebAuthenticationDetails

return this.getAuthenticationManager().authenticate(authRequest);     // (e) Manager에게 검증 요청
```

`getAuthenticationManager()`는 `AuthenticationManager` **인터페이스**를 반환하지만, 실제 객체(구현체)는 `ProviderManager`입니다.

### 2-3. `ProviderManager.authenticate()`

```java
Class<? extends Authentication> toTest = authentication.getClass();  // UsernamePasswordAuthenticationToken

for (AuthenticationProvider provider : getProviders()) {             // Provider(공급자)를 고름
    if (!provider.supports(toTest)) {                                // "너 이 토큰 처리할 줄 알아?"
        continue;
    }
    try {
        result = provider.authenticate(authentication);              // → AuthenticationProviderCustom.authenticate()
        if (result != null) {
            copyDetails(authentication, result);                     // IP, 세션 ID를 새 토큰에 복사
            break;
        }
    }
    catch (AccountStatusException ex) {   // LockedException, DisabledException
        throw ex;                         // 계정 상태 문제 → 다른 Provider 시도 없이 바로 던짐
    }
    catch (AuthenticationException ex) {  // BadCredentialsException, UsernameNotFoundException
        lastException = ex;               // 일단 기억해 두고 다음 Provider나 parent를 시도
    }
}
// (부모 ProviderManager 시도 ...)
if (result != null) {
    ((CredentialsContainer) result).eraseCredentials();  // 토큰에 남은 비밀번호 제거
    publishAuthenticationSuccess(result);                 // "로그인 성공" 이벤트 발행 (핸들러 호출과는 별개)
    return result;
}
throw lastException;                                      // 아무도 성공 못 하면 마지막 예외
```

> `AuthenticationProvider` 빈이 하나만 있으면 시큐리티가 그 빈을 쓰고, 기본 `DaoAuthenticationProvider`는 만들지 않습니다.
> 처음에는 `ProviderManager → DaoAuthenticationProvider → UserDetailsService` 순서였는데, `AuthenticationProviderCustom`을 빈으로 등록한 뒤로는 `ProviderManager → AuthenticationProviderCustom → UserDetailsServiceCustom` 순서입니다.

#### `supports()`가 필요한 이유

Provider가 "나는 이런 종류의 토큰만 처리할 수 있다"고 알려 주는 메서드입니다. 로그인 방식마다 필터가 만드는 토큰 클래스가 다르고, 그것을 검증하는 Provider도 다릅니다.

| 로그인 방식 | 필터가 만드는 토큰 | 처리하는 Provider |
|---|---|---|
| 폼 로그인 (이 프로젝트) | `UsernamePasswordAuthenticationToken` | `AuthenticationProviderCustom` (기본값은 `DaoAuthenticationProvider`) |
| 로그인 유지 (remember-me) | `RememberMeAuthenticationToken` | `RememberMeAuthenticationProvider` |
| JWT (Resource Server) | `BearerTokenAuthenticationToken` | `JwtAuthenticationProvider` |
| 소셜 로그인 (OAuth2) | `OAuth2LoginAuthenticationToken` | `OAuth2LoginAuthenticationProvider` |

```java
@Override
public boolean supports(Class<?> authentication) {
    // 들어온 토큰 클래스가 UsernamePasswordAuthenticationToken 이거나 그 자식이면 내가 처리
    return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
}
```

- 이 보장 덕분에 `authenticate()` 안에서 `(String) authentication.getCredentials()` 캐스팅을 안심하고 할 수 있습니다.
- `false`를 반환하면: Provider를 못 찾음 → `ProviderNotFoundException` → 이것도 `AuthenticationException`이므로 실패 핸들러로 감 → `authenticate()`는 한 번도 호출되지 않음.
- 실험: `supports()`를 잠깐 `return false;`로 바꾸고 로그인하면 "인증 시도" 로그가 안 찍히고 실패 화면으로 갑니다.

> 비유: `ProviderManager`는 접수 창구, Provider는 담당 부서, `supports()`는 부서 문에 붙은 "여권 업무만 처리합니다" 안내판입니다. 실제 심사는 부서 안(`authenticate()`)에서 합니다.

### 2-4. `AuthenticationProviderCustom.authenticate()` (직접 구현)

```java
UserDetails userDetails;
try {
    userDetails = userDetailsServiceCustom.loadUserByUsername(username);   // 사용자 조회
} catch (AuthenticationException e) {
    throw e;                                                               // UsernameNotFoundException 등은 그대로
} catch (RuntimeException e) {
    throw new InternalAuthenticationServiceException("사용자 조회 중 오류가 발생했습니다.", e); // DB 오류 → 실패 핸들러로
}

if (!userDetails.isAccountNonLocked()) throw new LockedException(...);                      // 1) 잠금 먼저
if (!passwordEncoder.matches(rawPassword, userDetails.getPassword())) throw new BadCredentialsException(...); // 2) 비밀번호
if (!userDetails.isEnabled()) throw new DisabledException(...);                             // 3) 활성화

return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
```

- **검사 순서**: 잠금을 비밀번호보다 먼저 검사합니다. 반대로 하면 잠긴 계정도 "비밀번호가 틀립니다"만 보입니다 → [06. 잠금 메시지가 안 나옴](06-troubleshooting.md#2-계정이-잠겼는데-비밀번호가-틀립니다만-나옴)
- **DB 오류 감싸기**: `RuntimeException`을 그대로 두면 `AuthenticationException`이 아니라서 실패 핸들러로 가지 않고 500 화면이 뜹니다 → [06. DB 오류](06-troubleshooting.md#6-db가-죽으면-로그인-시-500-화면)
- **반환 토큰**: 인자가 3개인 생성자는 내부에서 `super.setAuthenticated(true)`를 호출해 "인증 완료" 토큰이 됩니다. 비밀번호 자리는 `null`로 넘겨 토큰에 평문이 남지 않게 합니다.

#### 반환 타입이 다른데 어떻게 `result`에 들어가나

```java
// AuthenticationProviderCustom — 선언된 반환 타입은 Authentication
public Authentication authenticate(Authentication authentication) {
    return new UsernamePasswordAuthenticationToken(...);   // 실제 객체
}

// ProviderManager
Authentication result = provider.authenticate(authentication);
```

`UsernamePasswordAuthenticationToken`은 `Authentication` 인터페이스를 구현한 클래스입니다. 그래서 `Authentication` 타입 변수에 그대로 담을 수 있습니다(업캐스팅). 변수 타입은 `Authentication`이지만, 안에 든 실제 객체는 여전히 `UsernamePasswordAuthenticationToken`입니다(다형성).

## 3. 성공 흐름

```
ProviderManager.authenticate()  → return result
UsernamePasswordAuthenticationFilter.attemptAuthentication() → return
AbstractAuthenticationProcessingFilter.doFilter()
 ├ sessionStrategy.onAuthentication()       // 세션 ID 변경(세션 고정 보호), 동시 세션 등록
 └ successfulAuthentication()
    ├ SecurityContext 생성 후 인증 정보 저장 → 세션(SPRING_SECURITY_CONTEXT)에 저장
    └ successHandler.onAuthenticationSuccess()   // → LoginSuccessHandlerCustom
```

### `LoginSuccessHandlerCustom`

```java
public class LoginSuccessHandlerCustom extends SavedRequestAwareAuthenticationSuccessHandler {
    public LoginSuccessHandlerCustom(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
        setDefaultTargetUrl("/");                          // 저장된 요청이 없을 때 이동할 곳
    }

    public void onAuthenticationSuccess(...) {
        loginAttemptService.loginSucceeded(authentication.getName());   // 실패 횟수 0으로
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
```

`super.onAuthenticationSuccess()`는 부모 `SavedRequestAwareAuthenticationSuccessHandler`의 메서드입니다.

```java
// SavedRequestAwareAuthenticationSuccessHandler.onAuthenticationSuccess()
SavedRequest savedRequest = this.requestCache.getRequest(request, response); // 로그인 전에 가려던 요청이 있나?
if (savedRequest == null) {
    super.onAuthenticationSuccess(request, response, authentication);        // 없으면 → defaultTargetUrl("/")
    return;
}
clearAuthenticationAttributes(request);                  // 세션에 남은 이전 로그인 실패 예외 제거
String targetUrl = savedRequest.getRedirectUrl();        // 있으면 → 가려던 URL (끝에 ?continue)
getRedirectStrategy().sendRedirect(request, response, targetUrl);
```

> **이벤트와 핸들러는 다릅니다.** `publishAuthenticationSuccess()`는 `@EventListener`로 받을 수 있는 "로그인 성공 이벤트"를 발행할 뿐이고, 성공 핸들러는 그 다음에 필터가 직접 호출합니다.

## 4. 실패 흐름

```
AuthenticationProviderCustom.authenticate()   → throw BadCredentialsException
ProviderManager.authenticate()                → catch 후 lastException으로 기억 → throw
UsernamePasswordAuthenticationFilter.attemptAuthentication()  → catch 없음 → 호출한 곳으로
AbstractAuthenticationProcessingFilter.doFilter()
 └ catch (AuthenticationException ex)
    └ unsuccessfulAuthentication()
       ├ securityContextHolderStrategy.clearContext()           // SecurityContext 비우기
       └ failureHandler.onAuthenticationFailure()               // → LoginFailureHandlerCustom
```

### `LoginFailureHandlerCustom`

```java
if (exception instanceof BadCredentialsException) {
    loginAttemptService.loginFailed(username);       // 비밀번호가 틀린 경우만 실패 횟수 +1 (5회면 잠금)
}
request.getSession().setAttribute(LOGIN_ERROR_MESSAGE, resolveMessage(exception));
response.sendRedirect("/loginSecurity");
```

| 예외 | 언제 | 화면 메시지 |
|---|---|---|
| `UsernameNotFoundException` | 아이디 없음 | 아이디가 존재하지 않습니다. |
| `BadCredentialsException` | 비밀번호 틀림 | 비밀번호가 틀립니다. |
| `LockedException` | 5회 실패로 잠김 | 계정이 잠겨 있습니다. |
| `DisabledException` | `enabled = false` | 계정이 비활성화 되어 있습니다. |
| `InternalAuthenticationServiceException` | DB 오류 등 | 일시적인 오류가 발생했습니다. 잠시 후 다시 시도하세요. |
| 그 외 | - | 로그인에 실패했습니다. |

메시지는 세션에 넣고 redirect한 뒤, `PageController.loginPage()`가 **한 번 꺼내서 모델로 옮기고 세션에서 지웁니다**(새로고침하면 사라짐).

> 처음에는 `BadCredentialsException`이 나도 화면에 아무 반응이 없었습니다. `.failureHandler(failureHandler)`를 등록하고 핸들러에서 메시지를 처리하도록 바꿨습니다.

## 관련 문서

- [03. SecurityConfig 설정](03-security-config.md): `formLogin`, `successHandler`, `failureHandler` 등록 위치
- [04. 로그인 보호](04-login-protection.md): 실패 횟수, 계정 잠금, `LoginAttemptService`를 따로 만든 이유
