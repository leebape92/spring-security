# 04. 로그인 보호 (PreLoginFilter · 시도 제한 · 계정 잠금)

[← 03. SecurityConfig 설정](03-security-config.md) · [README](../README.md) · 다음: [05. 세션 관리 →](05-session.md)

비밀번호를 검사하기 **전**과 **후**에 붙인 보호 장치를 정리했습니다.

```mermaid
flowchart TD
    R[POST /loginProc] --> P{PreLoginFilter}
    P -->|IP당 1분 10회 초과| X1[로그인 화면<br/>시도가 너무 많습니다]
    P -->|아이디·비밀번호 빈 값| X2[로그인 화면<br/>아이디와 비밀번호를 입력하세요]
    P -->|통과| U[UsernamePasswordAuthenticationFilter]
    U --> C{AuthenticationProviderCustom}
    C -->|locked = true| L[LockedException<br/>계정이 잠겨 있습니다]
    C -->|비밀번호 틀림| B[BadCredentialsException<br/>failed_count + 1, 5회면 잠금]
    C -->|성공| S[LoginSuccessHandlerCustom<br/>failed_count = 0]
    L --> A[관리자 화면에서 잠금 해제]
```

## 1. PreLoginFilter가 필요한 이유

`PreLoginFilter`는 비밀번호를 검사하기 전에 먼저 걸러야 할 일이 있을 때 씁니다.

**왜 로그인 "전"인가**: Provider까지 가면 DB를 조회하고 BCrypt로 비밀번호를 비교합니다. BCrypt는 일부러 느리게 만든 알고리즘이라 CPU를 많이 씁니다. 비정상 요청을 그 전에 막으면 이 비용을 아낄 수 있습니다.

```
POST /loginProc
→ PreLoginFilter                          ← 여기서 막으면 아래는 실행 안 됨
→ UsernamePasswordAuthenticationFilter
→ AuthenticationProviderCustom            ← DB 조회 + BCrypt
```

| 실제로 쓰는 상황 | 하는 일 |
|---|---|
| 무차별 대입 공격 방어 | 같은 IP가 1분에 10번 넘게 시도하면 차단 (**이 프로젝트에 적용**) |
| CAPTCHA | "로봇이 아닙니다" 값을 먼저 검증 |
| IP 제한 | 사내 IP에서만 로그인 허용 |
| 점검 시간 | 점검 중에는 로그인을 막고 안내 페이지로 이동 |

## 2. PreLoginFilter 실행 순서

`OncePerRequestFilter`를 상속했습니다. 요청 하나에 한 번만 실행되도록 보장하는 부모 클래스입니다.

```
OncePerRequestFilter.doFilter()
 ├ shouldNotFilter(request)        // PreLoginFilter 가 오버라이드
 │   true  → filterChain.doFilter() 로 그냥 통과 (doFilterInternal 실행 안 함)
 │   false → ↓
 └ doFilterInternal(request, response, filterChain)   // PreLoginFilter 가 오버라이드
```

```java
@Override
protected boolean shouldNotFilter(HttpServletRequest request) {
    boolean isLoginPost = "/loginProc".equals(request.getServletPath())
                       && "POST".equalsIgnoreCase(request.getMethod());
    return !isLoginPost;            // 로그인 POST 가 아니면 이 필터는 건너뜀
}

@Override
protected void doFilterInternal(...) {
    String ip = request.getRemoteAddr();

    if (!loginRateLimiter.tryAcquire(ip)) {                  // ① 시도 횟수
        reject(request, response, "로그인 시도가 너무 많습니다. 1분 후 다시 시도하세요.");
        return;                                              // chain.doFilter 를 안 부르면 여기서 끝
    }
    if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {   // ② 빈 값
        reject(request, response, "아이디와 비밀번호를 입력하세요.");
        return;
    }
    filterChain.doFilter(request, response);                 // ③ 다음 필터 = UsernamePasswordAuthenticationFilter
}
```

`reject()`는 실패 핸들러와 같은 세션 키(`LOGIN_ERROR_MESSAGE`)에 메시지를 넣고 로그인 화면으로 redirect합니다. 그래서 로그인 화면은 메시지가 어디서 왔는지 신경 쓰지 않습니다.

### 빈 값을 백엔드에서도 막는 이유

- Postman이나 개발자도구로 보내면 화면의 `required` 검사를 건너뛰고 빈 값이 그대로 서버에 들어옵니다. **입력값 검사는 항상 백엔드에서도 해야 합니다.**
- 막지 않으면 DB 조회와 BCrypt 비교를 쓸데없이 하게 됩니다.
- 비밀번호를 비우고 보내도 그 아이디의 실패 횟수가 올라가는 문제가 있었습니다.

## 3. IP당 시도 횟수 제한 — `LoginRateLimiter`

필터 안에 있던 로직을 `@Component` 클래스로 분리했습니다. 필터는 "언제 검사할지", 이 클래스는 "어떻게 셀지"만 맡습니다.

```java
private static final int MAX_ATTEMPTS = 10;     // 허용 횟수
private static final long WINDOW_MS = 60_000;   // 1분
private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

public boolean tryAcquire(String ip) {
    long now = System.currentTimeMillis();
    Attempt attempt = attempts.compute(ip, (key, old) ->
            (old == null || now - old.startTime >= WINDOW_MS)
                    ? new Attempt(now)       // 처음이거나 1분 지남 → 1회부터
                    : old.increase());       // 1분 안 → +1
    boolean allowed = attempt.count <= MAX_ATTEMPTS;
    return allowed;
}
```

- **`ConcurrentHashMap`인 이유**: 빈은 하나뿐이라 모든 요청 스레드가 같은 Map을 씁니다.
- **`compute`인 이유**: "꺼내서 확인 → 바꿔서 넣기"를 키 단위로 한 번에(원자적으로) 처리합니다. `get` 후 `put`을 따로 하면 두 요청이 동시에 같은 값을 읽어 횟수가 덜 셀 수 있습니다.
- 람다를 안 쓰면 `new BiFunction<String, Attempt, Attempt>() { public Attempt apply(String key, Attempt old) { ... } }` 익명 클래스로 같은 일을 할 수 있습니다. 람다는 이것을 줄여 쓴 것입니다.
- **한계**: 메모리에 저장하므로 서버를 재시작하면 초기화되고, 서버가 여러 대면 공유되지 않습니다(실서비스는 Redis 등). 오래된 IP 항목을 지우는 처리도 아직 없습니다.

### `new PreLoginFilter(loginRateLimiter)`로 넘기는 이유

`PreLoginFilter`는 `@Component`가 아니라 `new`로 만들기 때문에 스프링이 필드를 주입해 주지 않습니다. 그래서 빈인 `SecurityConfig`가 `LoginRateLimiter`를 주입받고, 필터를 만들 때 생성자로 넘깁니다.

## 4. 실패 횟수와 계정 잠금

| 컬럼 (`tb_user`) | 의미 |
|---|---|
| `failed_count` | 연속 비밀번호 실패 횟수 |
| `locked` | `true`면 로그인 불가 (`isAccountNonLocked()` → `false`) |
| `enabled` | `false`면 비활성 계정 |

| 시점 | 처리 | 위치 |
|---|---|---|
| 비밀번호 틀림 | `failed_count + 1` → 5 이상이면 `locked = true` | `LoginFailureHandlerCustom` → `LoginAttemptService.loginFailed()` |
| 로그인 성공 | `failed_count = 0` (5회 전에 성공하면 초기화) | `LoginSuccessHandlerCustom` → `loginSucceeded()` |
| 관리자 잠금 해제 | `locked = false`, `failed_count = 0` | `AdminController` → `unlock()` |

```java
// UserRepository - JPQL 로 DB 에서 바로 계산 (읽고 + 1 해서 저장하는 사이에 다른 요청이 끼어들지 않음)
@Modifying
@Query("update UserEntity u set u.failedCount = u.failedCount + 1 where u.username = :username")
void increaseFailedCount(@Param("username") String username);

@Modifying
@Query("update UserEntity u set u.locked = true where u.username = :username and u.failedCount >= :max")
int lockIfExceeded(@Param("username") String username, @Param("max") int max);
```

- 실패 횟수는 `BadCredentialsException`일 때만 올립니다. 아이디가 없거나 이미 잠긴 경우는 올리지 않습니다.
- Provider가 **잠금을 비밀번호보다 먼저** 검사하므로, 잠긴 뒤에는 `failed_count`가 더 오르지 않고 "계정이 잠겨 있습니다"가 보입니다 → [06. 에러 기록](06-troubleshooting.md#2-계정이-잠겼는데-비밀번호가-틀립니다만-나옴)

### 관리자 잠금 해제

- 화면: `GET /admin` (`admin/admin.html`) — 회원 목록, 실패 횟수, 상태, 잠긴 계정에만 "잠금 해제" 버튼
- 처리: `POST /admin/users/{id}/unlock` → `redirect:/admin`
- `/admin/**`는 `hasRole("ADMIN")`이므로 `AdminController`에 따로 권한 코드를 넣지 않았습니다.

## 5. `LoginAttemptService`를 따로 만든 이유 (순환 참조)

스프링은 객체를 만들 때 **생성자에 필요한 객체를 먼저** 만듭니다. 실패 횟수 메서드를 `UserService`에 넣고 핸들러가 주입받으면 이렇게 됩니다.

```
① SecurityConfig 를 만들자
   → 생성자에 LoginFailureHandlerCustom 이 필요하네
② LoginFailureHandlerCustom 을 만들자
   → 생성자에 UserService 가 필요하네
③ UserService 를 만들자
   → 생성자에 PasswordEncoder 가 필요하네
④ PasswordEncoder 를 만들자
   → SecurityConfig 안의 passwordEncoder() 메서드를 호출해야 하네
   → 그런데 SecurityConfig 는 ①에서 아직 만드는 중!
```

④를 하려면 ①이 끝나야 하고, ①이 끝나려면 ④가 끝나야 합니다. 서로 기다리는 상태라 스프링 부트가 시작할 때 오류를 내고 멈춥니다.

| 구조 | 의존 방향 |
|---|---|
| `UserService`에 넣으면 | SecurityConfig → FailureHandler → UserService → PasswordEncoder → **SecurityConfig** (처음으로 돌아옴) |
| `LoginAttemptService`를 만들면 | SecurityConfig → FailureHandler → LoginAttemptService → UserRepository (끝) |

`LoginAttemptService`는 `PasswordEncoder`가 필요 없으므로 고리가 끊깁니다.

> **Repository는 엔티티 단위, Service는 기능 단위입니다.** 실패 횟수도 `tb_user` 테이블의 컬럼이므로 `LoginRepository`를 새로 만들지 않고 `UserRepository`에 메서드를 추가했습니다. 서비스만 `login` 패키지로 나눴습니다.

## 관련 문서

- [02. 폼 로그인 흐름](02-login-flow.md#4-실패-흐름): 실패 핸들러가 호출되는 과정
- [07. 테스트 방법](07-testing.md#2-수동-테스트-시나리오): 잠금, 시도 제한, 빈 값 테스트 방법
