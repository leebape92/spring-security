# 07. 테스트 방법

[← 06. 에러 해결 기록](06-troubleshooting.md) · [README](../README.md)

## 1. 자동 테스트

```powershell
.\gradlew.bat test
```

| 테스트 | 확인 내용 |
|---|---|
| `LoginRateLimiterTest.열한번째_시도는_차단된다` | 같은 IP 10회까지 허용, 11번째 차단 |
| `UserRepositoryTest.saveTest` | 사용자 저장·조회 |
| `UserRepositoryTest.signupEncodesPasswordAndSetsDefaultRole` | 회원가입 시 비밀번호 BCrypt 해시, 기본 권한 `ROLE_USER` |
| `UserRepositoryTest.signupRejectsDuplicateUsername` | 아이디 중복 가입 거부 |
| `SpringSecurityApplicationTests.contextLoads` | 스프링 컨텍스트가 뜨는지 (순환 참조 등) |

> `UserRepositoryTest`와 `contextLoads`는 `application-local.yml`의 MySQL에 연결합니다. MySQL이 켜져 있어야 통과합니다.

## 2. 수동 테스트 시나리오

로그인 화면은 `http://localhost:8080/loginSecurity`입니다.

| # | 시나리오 | 방법 | 기대 결과 | 관련 문서 |
|---|---|---|---|---|
| 1 | 저장된 요청으로 이동 | 로그아웃 상태로 `/mypage` 접속 → 로그인 | `/mypage?continue`로 이동 | [03](03-security-config.md#4-requestcache--pagerequestcache) |
| 2 | 개발자도구 요청 무시 | F12 연 상태로 1번 반복 | devtools.json이 아닌 `/mypage` 또는 `/`로 이동 | [06-1](06-troubleshooting.md#1-개발자도구를-연-채-로그인하면-404) |
| 3 | 실패 횟수 증가 | 틀린 비밀번호로 로그인 | "비밀번호가 틀립니다.", DB `failed_count` +1 | [04](04-login-protection.md#4-실패-횟수와-계정-잠금) |
| 4 | 계정 잠금 | 틀린 비밀번호 5회 → 맞는 비밀번호 | "계정이 잠겨 있습니다.", `locked = 1`, 횟수 더 안 오름 | [06-2](06-troubleshooting.md#2-계정이-잠겼는데-비밀번호가-틀립니다만-나옴) |
| 5 | 성공 시 초기화 | 틀린 비밀번호 2회 → 맞는 비밀번호 | `failed_count = 0` | [04](04-login-protection.md#4-실패-횟수와-계정-잠금) |
| 6 | 관리자 잠금 해제 | 관리자로 `/admin` → 잠긴 계정 "잠금 해제" | `locked = 0`, `failed_count = 0` | [04](04-login-protection.md#관리자-잠금-해제) |
| 7 | 권한 부족 | `ROLE_USER`로 `/admin` 접속 | 403 접근 거부 화면 | [03](03-security-config.md#3-인가-실패-처리-exceptionhandling--exceptiontranslationfilter) |
| 8 | IP 시도 제한 | 1분 안에 로그인 11회 | 11번째부터 "로그인 시도가 너무 많습니다." | [04](04-login-protection.md#3-ip당-시도-횟수-제한--loginratelimiter) |
| 9 | 빈 값 차단 | Postman으로 `password` 없이 `POST /loginProc` | "아이디와 비밀번호를 입력하세요.", `failed_count` 변화 없음 | [04](04-login-protection.md#빈-값을-백엔드에서도-막는-이유) |
| 10 | 세션 만료 | 로그인 후 60초 대기 → 메뉴 클릭 | `/loginSecurity?invalid=true`, "로그인이 만료됐습니다." | [05](05-session.md#2-세션-관련-설정) |
| 11 | 뒤로가기 | 만료 후 브라우저 뒤로가기 | 예전 화면 대신 다시 요청 → 로그인 화면 | [05](05-session.md#3-세션이-끊겼는데-뒤로가기-하면-로그인돼-보이는-문제) |
| 12 | 세션 타이머 | 로그인 후 헤더 확인 | `1:00`부터 1초씩 감소, 0에서 "만료됨" | [05](05-session.md#4-헤더에-세션-남은-시간-표시) |
| 13 | 동시 로그인 | 크롬과 시크릿 창에서 같은 계정 로그인 → 첫 창에서 메뉴 클릭 | `/loginSecurity?expired=true` | [05](05-session.md#2-세션-관련-설정) |
| 14 | DB 장애 | `net stop MySQL80` 후 로그인 | 500이 아니라 "일시적인 오류가 발생했습니다." | [06-6](06-troubleshooting.md#6-db가-죽으면-로그인-시-500-화면) |
| 15 | supports() 실험 | `supports()`를 잠시 `return false;`로 바꾸고 로그인 | "인증 시도" 로그 없이 실패 화면 | [02](02-login-flow.md#supports가-필요한-이유) |

### DB 확인 쿼리

```sql
SELECT id, username, role, locked, enabled, failed_count FROM tb_user;
```

## 3. Postman으로 로그인 테스트

브라우저와 Postman은 쿠키를 공유하지 않으므로 Postman에서 따로 로그인해야 합니다 → [06-7](06-troubleshooting.md#7-postman에서-관리자-요청이-200으로-보임)

1. Settings → **Automatically follow redirects** 끄기
2. 로그인

   | 항목 | 값 |
   |---|---|
   | Method / URL | `POST http://localhost:8080/loginProc` |
   | Body | `x-www-form-urlencoded`: `username`, `password` |
   | 기대 응답 | `302`, `Location: /` (실패 시 `/loginSecurity`), `Set-Cookie: JSESSIONID=...` |

3. 같은 Postman 창에서 보호된 API 호출 (쿠키가 자동으로 붙음)

   | 요청 | 권한 | 기대 응답 |
   |---|---|---|
   | `POST /user/signup` (JSON: `username`, `password`, `passwordConfirm`) | 누구나 | 201 / 400 / 409 |
   | `GET /user/{id}` | 로그인 | 200 / 404 |
   | `GET /user/getUserList` | 관리자 | 200 / 403 |
   | `POST /admin/users/{id}/unlock` | 관리자 | 302 → `/admin` |

## 4. 로그로 흐름 확인

```yaml
# application-local.yml
logging:
  level:
    org.springframework.security: TRACE   # 기본은 DEBUG
```

| 로그 | 의미 |
|---|---|
| `Invoking PreLoginFilter (6/14)` | 몇 번째 필터가 실행되는지 |
| `isLoginPost=false, uri=...` | `PreLoginFilter.shouldNotFilter()` 결과 |
| `Saved request http://.../mypage?continue to session` | RequestCache에 저장됨 |
| `Did not save request since it did not match [...]` | `pageRequestCache()` 조건에 맞지 않아 저장 안 함 |
| `Redirecting to http://.../loginSecurity` | 로그인 화면으로 이동 |

`curl`로 Accept 헤더를 바꿔 가며 RequestCache 동작을 확인할 수도 있습니다. 응답에 `Set-Cookie`가 있으면 저장하려고 세션을 만든 것입니다.

```powershell
curl.exe -s -o NUL -D - -H "Accept: */*" http://localhost:8080/.well-known/appspecific/com.chrome.devtools.json
```

## 관련 문서

- [README](../README.md#실행-방법): 실행 방법
