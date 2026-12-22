# 06. 에러 해결 기록

[← 05. 세션 관리](05-session.md) · [README](../README.md) · 다음: [07. 테스트 방법 →](07-testing.md)

프로젝트를 만들면서 실제로 겪은 문제를 **증상 → 원인 → 해결** 순서로 정리했습니다.

| # | 증상 | 분류 |
|---|---|---|
| 1 | [개발자도구를 연 채 로그인하면 404](#1-개발자도구를-연-채-로그인하면-404) | 시큐리티 설정 |
| 2 | [계정이 잠겼는데 "비밀번호가 틀립니다"만 나옴](#2-계정이-잠겼는데-비밀번호가-틀립니다만-나옴) | 인증 로직 |
| 3 | [PreLoginFilter가 실행되지 않음](#3-preloginfilter가-실행되지-않음) | 필터 |
| 4 | [서버 시작 시 순환 참조 오류](#4-서버-시작-시-순환-참조-오류) | 빈 주입 |
| 5 | [생성자 관련 컴파일 오류](#5-생성자-관련-컴파일-오류) | 빈 주입 |
| 6 | [DB가 죽으면 로그인 시 500 화면](#6-db가-죽으면-로그인-시-500-화면) | 예외 처리 |
| 7 | [Postman에서 관리자 요청이 200으로 보임](#7-postman에서-관리자-요청이-200으로-보임) | 테스트 |
| 8 | [세션 타이머가 1:00에서 줄지 않음](#8-세션-타이머가-100에서-줄지-않음) | 화면 / IDE |
| 9 | [고친 코드가 실행 중인 서버에 반영되지 않음](#9-고친-코드가-실행-중인-서버에-반영되지-않음) | IDE |
| 10 | [로그인 실패 시 화면에 아무 반응이 없음](#10-로그인-실패-시-화면에-아무-반응이-없음) | 시큐리티 설정 |

---

## 1. 개발자도구를 연 채 로그인하면 404

**증상**: F12를 열어 둔 상태로 로그인하면 `localhost:8080/.well-known/appspecific/com.chrome.devtools.json?continue`로 이동하고 Whitelabel Error Page(404)가 뜹니다.

**원인**
1. 개발자도구를 열면 크롬이 `/.well-known/appspecific/com.chrome.devtools.json`을 혼자 요청합니다.
2. 이 주소는 `permitAll`이 아니라서, 시큐리티가 "로그인 전에 들어가려던 페이지"로 세션(RequestCache)에 저장합니다.
3. 로그인에 성공하면 `SavedRequestAwareAuthenticationSuccessHandler`가 저장된 그 주소로 보냅니다.

**해결**: `.requestCache(...)`에 직접 만든 `pageRequestCache()`를 넣어 **GET이면서 Accept에 `text/html`이 있는 요청**(주소창 입력, 링크 클릭)만 저장하도록 바꿨습니다. 개발자도구, `fetch`/`$.ajax`, 이미지 요청은 Accept가 `*/*` 등이라 저장하지 않습니다. 막힌 메뉴를 눌렀다가 로그인하면 그 메뉴로 돌아가는 기능은 그대로 동작합니다.

자세한 설명: [03. pageRequestCache](03-security-config.md#4-requestcache--pagerequestcache)

> 이 설정을 넣었는데도 같은 증상이 나왔던 적이 있습니다. 소스가 아니라 이클립스가 예전 컴파일 결과로 실행한 것이 원인이었습니다 → [9번](#9-고친-코드가-실행-중인-서버에-반영되지-않음)

## 2. 계정이 잠겼는데 "비밀번호가 틀립니다"만 나옴

**증상**: 실패 횟수가 5를 넘어 DB에서 `locked = 1`이 됐는데도, 화면에는 "비밀번호가 틀립니다."만 나오고 `failed_count`가 계속 올라갔습니다(7, 8 ...).

**원인**: `AuthenticationProviderCustom.authenticate()`가 **비밀번호를 먼저** 검사했습니다. 틀린 비밀번호로 시도하면 잠금 검사까지 가지 못하고 `BadCredentialsException`이 납니다. 그래서 `resolveMessage()`의 `LockedException` 분기에 들어갈 일이 없었습니다.

**해결**: 계정 잠금을 먼저 확인하도록 순서를 바꿨습니다.

```java
if (!userDetails.isAccountNonLocked()) throw new LockedException("계정이 잠겨 있습니다.");   // 1) 잠금
if (!passwordEncoder.matches(rawPassword, userDetails.getPassword())) throw new BadCredentialsException(...); // 2) 비밀번호
```

잠긴 뒤에는 `BadCredentialsException`이 나지 않으므로 `failed_count`도 더 오르지 않습니다.

## 3. PreLoginFilter가 실행되지 않음

### 3-1. 검사하는 주소가 달랐음

**증상**: 로그인해도 `[PreLoginFilter] 로그인 시도` 로그가 찍히지 않았습니다.

**원인**: `shouldNotFilter()`에서 `/login`을 검사했는데, 실제 로그인 주소는 `loginProcessingUrl("/loginProc")`이었습니다. 모든 요청에서 `true`(건너뜀)가 반환됐습니다.

**해결**: `"/loginProc".equals(request.getServletPath())`로 고쳤습니다.

### 3-2. 필터를 `@Component`로 만들면 안 되는 이유

`Filter` 타입 빈은 스프링 부트가 **서블릿 컨테이너 필터로 자동 등록**합니다. 그 필터는 시큐리티 필터 체인 **뒤**에서 실행되는데, `POST /loginProc`는 시큐리티 체인 안에서 응답(redirect)이 끝나므로 그 필터에는 도달하지 않습니다. 또 `addFilterBefore`로도 등록하면 두 번 등록됩니다.

→ `@Component` 없이 `SecurityConfig`에서 `new PreLoginFilter(...)`로 시큐리티 체인 안에만 등록합니다.

## 4. 서버 시작 시 순환 참조 오류

**증상**: 실패 횟수 메서드를 `UserService`에 넣고 실패 핸들러에서 주입받자 서버가 시작되지 않았습니다.

**원인**: SecurityConfig → FailureHandler → UserService → PasswordEncoder → SecurityConfig(아직 만드는 중)로 의존이 한 바퀴 돕니다.

**해결**: `PasswordEncoder`가 필요 없는 `LoginAttemptService`를 따로 만들었습니다 → [04. 순환 참조](04-login-protection.md#5-loginattemptservice를-따로-만든-이유-순환-참조)

## 5. 생성자 관련 컴파일 오류

### 5-1. 생성자가 이미 있다는 오류

**원인**: `LoginSuccessHandlerCustom`에 `@RequiredArgsConstructor`가 붙은 상태에서 `setDefaultTargetUrl("/")`를 호출하려고 생성자를 직접 만들었습니다. Lombok이 만든 생성자와 직접 만든 생성자의 인자가 같아 중복됐습니다.

**해결**: `@RequiredArgsConstructor`를 지우고 직접 만든 생성자만 남겼습니다.

### 5-2. `new PreLoginFilter()`에서 빨간 줄

**원인**: `PreLoginFilter`에 `LoginRateLimiter`를 받는 생성자를 추가하자, 기본 생성자(인자 없음)가 사라졌습니다. `SecurityConfig`의 `new PreLoginFilter()`가 컴파일되지 않습니다.

**해결**: `SecurityConfig`에 `LoginRateLimiter` 필드를 추가하고 `new PreLoginFilter(loginRateLimiter)`로 넘겼습니다.

## 6. DB가 죽으면 로그인 시 500 화면

**재현**: 관리자 권한 명령 프롬프트에서 MySQL을 멈추고 로그인합니다.

```powershell
net stop MySQL80
```

```powershell
net start MySQL80
```

**원인**: `ProviderManager`와 로그인 필터는 `AuthenticationException`만 잡습니다. `loadUserByUsername()`에서 나는 DB 예외(`DataAccessException` 등)는 여기에 걸리지 않아 톰캣까지 올라가고 500 화면이 뜹니다.

**해결**: 사용자 조회 중 시스템 오류를 인증 예외로 감쌌습니다.

```java
UserDetails userDetails;
try {
    userDetails = userDetailsServiceCustom.loadUserByUsername(username);
} catch (AuthenticationException e) {
    throw e;                      // UsernameNotFoundException 등 원래 인증 예외는 그대로 던짐
} catch (RuntimeException e) {
    // DB 연결 실패 같은 시스템 오류 → 인증 예외로 감싸야 실패 핸들러로 감
    log.error("사용자 조회 중 오류 - username : {}", username, e);
    throw new InternalAuthenticationServiceException("사용자 조회 중 오류가 발생했습니다.", e);
}
```

`LoginFailureHandlerCustom.resolveMessage()`에 `InternalAuthenticationServiceException` 분기를 추가해, 로그인 화면에 "일시적인 오류가 발생했습니다. 잠시 후 다시 시도하세요."가 나옵니다.

## 7. Postman에서 관리자 요청이 200으로 보임

**증상**: 브라우저에서 관리자로 로그인한 뒤 Postman으로 `POST /admin/users/1/unlock`을 보냈더니 200이 나왔는데, 잠금은 풀리지 않았습니다.

**원인**: 브라우저와 Postman은 **쿠키(JSESSIONID)를 공유하지 않습니다.** Postman 요청은 로그인 안 한 요청이라 302로 로그인 화면에 보내졌고, Postman이 redirect를 자동으로 따라가 **로그인 화면 HTML의 200**을 보여 준 것입니다.

**해결 (Postman에서 로그인하고 테스트)**
1. Settings → **Automatically follow redirects** 끄기 (302를 그대로 보기 위해)
2. `POST /loginProc`, Body `x-www-form-urlencoded`, `username` / `password` 입력 → 응답 쿠키에 `JSESSIONID` 확인
3. 같은 Postman에서 `POST /admin/users/1/unlock` → `302 Location: /admin`이면 성공

> CSRF를 끈 상태라 가능한 방법입니다. CSRF를 켜면 토큰도 같이 보내야 합니다.

## 8. 세션 타이머가 1:00에서 줄지 않음

**증상**: 헤더에 `세션 1:00`만 보이고 줄지 않습니다. 콘솔:

```
GET http://localhost:8080/js/jquery-3.7.1.min.js net::ERR_ABORTED 404 (Not Found)
Refused to execute script from '.../jquery-3.7.1.min.js' because its MIME type ('application/json') is not executable
Uncaught ReferenceError: $ is not defined at common.js:5
```

**원인**

| 오류 | 의미 |
|---|---|
| 404 | `layout.html`은 `/js/jquery-3.7.1.min.js`를 불러오는데 `static/js`에 파일이 없음 |
| MIME type `application/json` | 404 응답 본문이 JSON 오류 메시지라 브라우저가 스크립트로 실행하지 않음 |
| `$ is not defined` | jQuery가 없어서 `common.js` 첫 줄에서 멈춤 → 타이머 시작 안 됨 |

`1:00`이 보이는 것은 서버(`th:text`)가 그려 준 값이라 JS와 관계없이 나옵니다.

**해결**: 둘 중 하나

- `https://code.jquery.com/jquery-3.7.1.min.js`를 `src/main/resources/static/js/jquery-3.7.1.min.js`로 저장 (파일 형식 "모든 파일", `.txt`가 붙지 않게)
- 또는 `layout.html`에서 CDN 주소 `<script src="https://code.jquery.com/jquery-3.7.1.min.js" defer></script>`로 불러오기

## 9. 고친 코드가 실행 중인 서버에 반영되지 않음

**증상**
- `<head>`에 scripts 조각을 넣었는데, 서버가 보내는 HTML에 `<script>`가 없음
- `pageRequestCache()`를 넣었는데도 1번 증상(devtools 404)이 계속됨

**원인**: 이클립스는 `src`가 아니라 **`bin/main`에 복사·컴파일한 결과**로 서버를 실행합니다. 이클립스 밖(다른 편집기, git, AI 도구 등)에서 파일을 바꾸면 이클립스가 알아채지 못해 `bin/main`이 예전 상태로 남습니다.

실제로 확인한 내용:
- `bin/main/templates/notice/notice.html`에는 scripts 조각이 없었고, `build/resources/main`(gradle 빌드)에는 있었습니다.
- `bin/main/.../SecurityConfig.class`를 `javap -c`로 열어 보니 `pageRequestCache()`가 `aconst_null; areturn`(= `return null;`)으로 컴파일되어 있었습니다. `requestCache(null)`이면 기본 캐시가 쓰입니다.

**해결**
1. Project Explorer에서 프로젝트 선택 → **F5 (Refresh)**
2. 그래도 안 되면 **Project → Clean...**
3. 서버 재시작
4. 예방: **Window → Preferences → General → Workspace → Refresh using native hooks or polling** 켜기

> 의심될 때는 `gradlew bootRun`으로 다른 포트에 띄워 같은 요청을 비교하면 소스 문제인지 IDE 문제인지 바로 구분됩니다.
>
> ```powershell
> .\gradlew.bat bootRun --args=--server.port=8081
> ```

## 10. 로그인 실패 시 화면에 아무 반응이 없음

**증상**: 로그에는 `BadCredentialsException`이 찍히는데 화면에는 아무 안내가 없습니다.

**해결**: `formLogin`에 `.failureHandler(failureHandler)`를 등록하고, `LoginFailureHandlerCustom`에서 예외 종류별 메시지를 세션에 담아 로그인 화면으로 보냈습니다 → [02. 실패 흐름](02-login-flow.md#4-실패-흐름)

## 관련 문서

- [07. 테스트 방법](07-testing.md): 위 문제들을 다시 확인하는 방법
