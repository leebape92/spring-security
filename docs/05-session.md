# 05. 세션 관리 (로그인 유지 · 만료 · 동시 로그인 · 화면 타이머)

[← 04. 로그인 보호](04-login-protection.md) · [README](../README.md) · 다음: [06. 에러 해결 기록 →](06-troubleshooting.md)

## 1. 로그인 상태는 어디에 저장되나

```
로그인 성공
 → SecurityContext(인증 정보)를 세션 속성 SPRING_SECURITY_CONTEXT 에 저장 (HttpSessionSecurityContextRepository)
 → 브라우저는 JSESSIONID 쿠키를 받음

다음 요청
 → JSESSIONID 로 세션을 찾음
 → SecurityContextHolderFilter 가 세션에서 SecurityContext 를 꺼내 SecurityContextHolder 에 넣음
 → 컨트롤러에서 @AuthenticationPrincipal 등으로 사용
```

로그인 유지 시간은 세션 유지 시간과 같습니다.

```yaml
# application-local.yml - 테스트하기 쉽게 60초로 짧게 설정
server:
  servlet:
    session:
      timeout: 60s
```

마지막 요청 후 60초 동안 아무 요청이 없으면 세션이 사라집니다. 요청할 때마다 다시 60초부터 셉니다.

## 2. 세션 관련 설정

| 설정 | 동작 | 로그인 화면 문구 |
|---|---|---|
| `sessionCreationPolicy(IF_REQUIRED)` | 필요할 때만 세션 생성 (기본값) | - |
| `invalidSessionUrl("/loginSecurity?invalid=true")` | 서버가 모르는 세션 ID로 요청 → 이동. **타임아웃과 서버 재시작은 구분할 수 없습니다.** | 로그인이 만료됐습니다. |
| `maximumSessions(1)` | 한 계정당 동시 세션 1개 | - |
| `maxSessionsPreventsLogin(false)` | `false`: 새 로그인 허용 + 기존 세션 만료 / `true`: 새 로그인 차단 | - |
| `expiredUrl("/loginSecurity?expired=true")` | 다른 곳 로그인으로 만료된 **기존** 세션이 다음 요청 시 이동 | 다른 곳에서 같은 계정으로 로그인해 이 세션이 종료됐습니다. |

> 동시 세션 제한이 제대로 동작하려면 `SessionRegistry`와 `HttpSessionEventPublisher` 빈이 필요합니다 → [03. 빈](03-security-config.md#9-빈)

## 3. 세션이 끊겼는데 뒤로가기 하면 로그인돼 보이는 문제

### 증상

세션이 만료될 때까지 기다린 뒤 브라우저 뒤로가기를 누르면, 헤더에 `leebape92님`이 그대로 보였습니다.

### 원인: 뒤로·앞으로 캐시(bfcache)

브라우저는 뒤로가기 때 서버에 요청하지 않고 **메모리에 보관해 둔 예전 화면**을 그대로 보여 줍니다. 서버는 이 동작을 알 수 없으므로, 예전 화면에 찍혀 있던 사용자 이름이 그대로 보입니다.

### 해결: 캐시에서 꺼낸 화면이면 다시 요청

```javascript
// static/js/common.js (모든 화면이 layout.html 의 scripts 조각으로 불러옴)
$(window).on('pageshow', function (event) {
    if (event.originalEvent.persisted) {   // jQuery 이벤트는 브라우저 이벤트를 감싸므로 originalEvent 에서 꺼냄
        location.reload();                  // 서버에 다시 요청 → 세션이 없으면 로그인 화면으로
    }
});
```

`persisted`가 `true`이면 bfcache에서 꺼낸 화면입니다.

## 4. 헤더에 세션 남은 시간 표시

### 서버: 모든 화면 모델에 세션 시간 넣기

```java
// common/SessionInfoAdvice.java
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
```

- `@ControllerAdvice` + `@ModelAttribute`: 모든 컨트롤러가 화면을 그리기 전에 이 값을 모델에 넣습니다.
- Thymeleaf 3.1부터는 템플릿에서 `#session`을 직접 쓸 수 없어서, 이렇게 모델로 넘깁니다.
- `getSession(false)`를 쓰는 이유: `getSession()`은 세션이 없으면 만들어 버립니다. 화면을 보기만 해도 세션이 생기면 안 됩니다.

### 화면: 서버 값으로 먼저 그리고, JS로 1초씩 줄이기

```html
<!-- fragments/layout.html (로그인 사용자에게만) -->
<span class="session-timer" th:if="${sessionTimeoutSeconds != null}" th:data-seconds="${sessionTimeoutSeconds}">
    세션 <span class="session-timer__value"
              th:text="|${sessionTimeoutSeconds / 60}:${#numbers.formatInteger(sessionTimeoutSeconds % 60, 2)}|">--:--</span>
</span>
```

- `th:text`: JS가 실행되기 전에도 `1:00`이 바로 보이게 합니다(뒤로가기를 빠르게 눌러도 `--:--`가 안 보임).
- `common.js`가 `data-seconds`를 읽어 `setInterval`로 1초마다 줄이고, 0이 되면 `만료됨`을 표시합니다.
- 일부러 자동 새로고침은 하지 않습니다. 다음 요청 때 서버가 `invalidSessionUrl`로 보냅니다.

> 타이머는 "이 화면을 받은 시점부터" 셉니다. 다른 탭에서 요청하면 실제 세션은 연장되지만 이 화면의 타이머는 모릅니다.

### 공통 스크립트 조각

```html
<!-- fragments/layout.html -->
<th:block th:fragment="scripts">
    <script th:src="@{/js/jquery-3.7.1.min.js}" defer></script>
    <script th:src="@{/js/common.js}" defer></script>
</th:block>

<!-- 각 화면 <head> -->
<th:block th:replace="~{fragments/layout :: scripts}"></th:block>
```

`defer` 스크립트는 HTML을 다 읽은 뒤 **적힌 순서대로** 실행되므로, jQuery가 먼저 준비된 다음 `common.js`가 실행됩니다.

> jQuery 파일이 `static/js`에 없으면 `$ is not defined`가 나고 타이머가 멈춥니다 → [06. 에러 기록](06-troubleshooting.md#8-세션-타이머가-100에서-줄지-않음)

## 관련 문서

- [03. SecurityConfig 설정](03-security-config.md#7-세션-관리-sessionmanagement)
- [07. 테스트 방법](07-testing.md#2-수동-테스트-시나리오): 세션 만료, 동시 로그인 테스트
