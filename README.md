# Spring Security 폼 로그인 학습 프로젝트

Spring Boot 서블릿 구조와 Spring Security 폼 로그인의 내부 동작을 **프레임워크 소스를 따라가며** 공부하고, 그 위에 로그인 보호 기능(시도 제한, 계정 잠금, 세션 관리)을 직접 붙여 본 개인 학습 프로젝트입니다.

![Java](https://img.shields.io/badge/Java-17-007396)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.6-6DB33F)
![Spring Security](https://img.shields.io/badge/Spring%20Security-6.5.5-6DB33F)
![MySQL](https://img.shields.io/badge/MySQL-8-4479A1)

> 작성자: [leebape92](https://github.com/leebape92)

## 목차

- [무엇을 공부했나](#무엇을-공부했나)
- [주요 기능](#주요-기능)
- [로그인 요청 한눈에 보기](#로그인-요청-한눈에-보기)
- [기술 스택](#기술-스택)
- [프로젝트 구조](#프로젝트-구조)
- [화면과 API](#화면과-api)
- [실행 방법](#실행-방법)
- [문서](#문서)
- [학습용 설정 (실서비스 전에 바꿀 것)](#학습용-설정-실서비스-전에-바꿀-것)

## 무엇을 공부했나

- 요청 하나가 **톰캣 → `DelegatingFilterProxy` → `FilterChainProxy` → 보안 필터 → `DispatcherServlet`** 으로 가는 길
- `UsernamePasswordAuthenticationFilter` → `ProviderManager` → `AuthenticationProvider` → 성공/실패 핸들러로 이어지는 **폼 로그인 내부 흐름**
- 직접 오버라이드한 메서드(`attemptAuthentication`, `authenticate`, `supports`, `onAuthenticationSuccess` ...)가 **언제, 누구에게 호출되는지**
- 필터 순서, RequestCache, 세션 정책 같은 설정이 실제로 어떤 동작을 바꾸는지

## 주요 기능

| 기능 | 설명 | 문서 |
|---|---|---|
| 커스텀 폼 로그인 | 직접 만든 `AuthenticationProvider`, `UserDetailsService`, 성공/실패 핸들러 | [02](docs/02-login-flow.md) |
| 로그인 전 검사 필터 | `PreLoginFilter`: IP당 1분 10회 제한, 빈 아이디·비밀번호 차단 | [04](docs/04-login-protection.md) |
| 실패 횟수와 계정 잠금 | 비밀번호 5회 실패 시 잠금, 성공 시 초기화, 관리자 화면에서 잠금 해제 | [04](docs/04-login-protection.md#4-실패-횟수와-계정-잠금) |
| 권한별 접근 제어 | 누구나 / 로그인 사용자 / `ROLE_ADMIN` 구분, 권한 부족 시 403 화면 | [03](docs/03-security-config.md#2-url-권한-authorizehttprequests--authorizationfilter) |
| 로그인 후 원래 페이지로 이동 | 화면 이동 요청만 저장하는 `pageRequestCache()` (개발자도구 요청 무시) | [03](docs/03-security-config.md#4-requestcache--pagerequestcache) |
| 세션 관리 | 동시 로그인 1개, 만료·중복 로그인 안내, 헤더에 남은 시간 표시, 뒤로가기 캐시 대응 | [05](docs/05-session.md) |
| 오류 처리 | DB 장애 시 500 대신 로그인 화면 안내, 회원가입 API 예외를 JSON으로 응답 | [06](docs/06-troubleshooting.md#6-db가-죽으면-로그인-시-500-화면) |

## 로그인 요청 한눈에 보기

```mermaid
flowchart LR
    B[브라우저<br/>POST /loginProc] --> P[PreLoginFilter<br/>시도 제한 · 빈 값]
    P --> U[UsernamePassword<br/>AuthenticationFilter]
    U --> M[ProviderManager]
    M --> C[AuthenticationProviderCustom<br/>잠금 → 비밀번호 → 활성화]
    C --> D[(MySQL<br/>tb_user)]
    C -->|성공| S[LoginSuccessHandlerCustom<br/>실패 횟수 초기화 → 원래 페이지]
    C -->|실패| F[LoginFailureHandlerCustom<br/>실패 횟수 +1 → 로그인 화면]
```

자세한 단계별 소스 흐름은 [02. 폼 로그인 흐름](docs/02-login-flow.md)에 있습니다.

## 기술 스택

| 구분 | 사용 |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 3.5.6, Spring Security 6.5.5, Spring Data JPA, Bean Validation |
| View | Thymeleaf, thymeleaf-extras-springsecurity6, jQuery 3.7.1 |
| DB | MySQL 8 (Hibernate `ddl-auto: update`) |
| Build / IDE | Gradle, Eclipse (STS) |
| Etc | Lombok, JUnit 5 |

## 프로젝트 구조

```
src/main/java/com/example/demo
├── SpringSecurityApplication.java
├── PageController.java                 # 화면 이동 (/, /loginSecurity, /signup, /notice, /mypage, /access-denied)
├── admin
│   └── AdminController.java            # 회원 관리 화면, 계정 잠금 해제 (/admin/**)
├── common
│   └── SessionInfoAdvice.java          # 모든 화면 모델에 세션 유지 시간(초) 추가
├── login/service
│   ├── LoginAttemptService.java        # 실패 횟수 증가·잠금·초기화·해제
│   └── LoginRateLimiter.java           # IP당 1분 10회 시도 제한 (메모리)
├── security
│   ├── config/SecurityConfig.java      # SecurityFilterChain, RequestCache, 세션, 빈 설정
│   ├── filter/PreLoginFilter.java      # 로그인 처리 직전 필터
│   ├── authentication
│   │   ├── AuthenticationProviderCustom.java  # 인증 로직 (잠금 → 비밀번호 → 활성화)
│   │   ├── UserDetailsServiceCustom.java      # username 으로 사용자 조회
│   │   └── UserDetailsCustom.java             # UserEntity 를 감싼 UserDetails
│   └── handler
│       ├── LoginSuccessHandlerCustom.java     # 성공: 실패 횟수 초기화, 저장된 페이지로 이동
│       └── LoginFailureHandlerCustom.java     # 실패: 실패 횟수 증가, 예외별 메시지
└── user
    ├── controller/UserController.java         # 회원 REST API (/user/**)
    ├── controller/UserApiExceptionHandler.java # UserController 전용 예외 → JSON
    ├── service/UserService.java
    ├── repository/UserRepository.java          # 실패 횟수·잠금 JPQL update 포함
    ├── entity/UserEntity.java                  # tb_user
    ├── dto/ (SignupRequest, UserDTO)
    └── exception/ (DuplicateUsernameException, UserNotFoundException)

src/main/resources
├── application.yml / application-local.yml
├── templates/  (fragments/layout, index, login, signup, mypage, notice, admin, error)
└── static/     (css/site.css, css/auth.css, js/common.js, js/signup.js)

docs/            # 주제별 학습 문서 (아래 "문서" 참고)
```

## 화면과 API

| URL | 메서드 | 권한 | 설명 |
|---|---|---|---|
| `/` | GET | 누구나 | 인덱스 |
| `/loginSecurity` | GET | 누구나 | 로그인 화면 (로그인 상태면 `/`로 이동) |
| `/loginProc` | POST | 누구나 | 로그인 처리 (시큐리티가 가로챔, `username` / `password`) |
| `/logout` | POST | 누구나 | 로그아웃 |
| `/signup` | GET | 누구나 | 회원가입 화면 |
| `/user/signup` | POST | 누구나 | 회원가입 API (JSON) |
| `/notice` | GET | 누구나 | 공지사항 |
| `/mypage` | GET | 로그인 | 마이페이지 |
| `/user/{id}` | GET | 로그인 | 회원 단건 조회 API |
| `/admin` | GET | ADMIN | 회원 관리 (실패 횟수, 잠금 상태) |
| `/admin/users/{id}/unlock` | POST | ADMIN | 계정 잠금 해제 |
| `/user/getUserList` | GET | ADMIN | 회원 목록 API |
| `/access-denied` | ALL | 누구나 | 권한 부족 시 forward 되는 403 화면 |

## 실행 방법

### 1. 준비

- JDK 17
- MySQL 8 실행 후 데이터베이스 생성

```sql
CREATE DATABASE security DEFAULT CHARACTER SET utf8mb4;
```

### 2. 설정

`src/main/resources/application-local.yml`의 DB 접속 정보를 내 환경에 맞게 바꿉니다. 테이블(`tb_user`)은 `ddl-auto: update`로 자동 생성됩니다.

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/security?serverTimezone=Asia/Seoul&characterEncoding=UTF-8
    username: <DB 사용자>
    password: <DB 비밀번호>

server:
  servlet:
    session:
      timeout: 60s   # 세션 만료를 빨리 확인하려고 짧게 설정
```

### 3. jQuery 파일

화면은 `/js/jquery-3.7.1.min.js`를 불러옵니다. 파일이 없으면 [jquery-3.7.1.min.js](https://code.jquery.com/jquery-3.7.1.min.js)를 `src/main/resources/static/js/`에 저장하세요. 없으면 세션 타이머 등 화면 스크립트가 동작하지 않습니다 → [06-8](docs/06-troubleshooting.md#8-세션-타이머가-100에서-줄지-않음)

### 4. 실행

```powershell
.\gradlew.bat bootRun
```

`http://localhost:8080` 접속 → 회원가입 → 로그인.
이클립스에서는 `SpringSecurityApplication`을 실행합니다. 이클립스 밖에서 파일을 바꿨다면 **F5(Refresh)** 후 재시작하세요 → [06-9](docs/06-troubleshooting.md#9-고친-코드가-실행-중인-서버에-반영되지-않음)

### 5. 관리자 계정 만들기

회원가입하면 `ROLE_USER`로 저장됩니다. 관리자 화면을 보려면 DB에서 권한을 바꾼 뒤 다시 로그인합니다.

```sql
UPDATE tb_user SET role = 'ROLE_ADMIN' WHERE username = '<아이디>';
```

### 6. 테스트

```powershell
.\gradlew.bat test
```

수동 테스트 시나리오(잠금, 시도 제한, 세션 만료, DB 장애 등)는 [07. 테스트 방법](docs/07-testing.md)에 있습니다.

## 문서

읽는 순서대로 정리했습니다. 각 문서 위쪽에 이전/다음 링크가 있습니다.

| # | 문서 | 내용 |
|---|---|---|
| 01 | [서블릿 구조와 시큐리티 필터 체인](docs/01-servlet-and-filter-chain.md) | 톰캣 → 필터 → DispatcherServlet, 이 프로젝트의 보안 필터 14개 순서, `@RestControllerAdvice` 예외 흐름 |
| 02 | [폼 로그인 흐름](docs/02-login-flow.md) | `doFilter` → `attemptAuthentication` → `ProviderManager` → Provider → 성공/실패 핸들러, `supports()`의 의미 |
| 03 | [SecurityConfig 설정 설명](docs/03-security-config.md) | URL 권한, 인가 실패, `pageRequestCache()`, formLogin, logout, 세션, 필터 등록, CSRF |
| 04 | [로그인 보호](docs/04-login-protection.md) | `PreLoginFilter`, `LoginRateLimiter`, 실패 횟수·계정 잠금, `LoginAttemptService`와 순환 참조 |
| 05 | [세션 관리](docs/05-session.md) | 로그인 유지 원리, 만료·동시 로그인, 뒤로가기 캐시, 헤더 세션 타이머 |
| 06 | [에러 해결 기록](docs/06-troubleshooting.md) | 겪었던 문제 10가지의 증상 → 원인 → 해결 |
| 07 | [테스트 방법](docs/07-testing.md) | 자동 테스트, 수동 시나리오 15개, Postman, 로그 확인 |

## 학습용 설정 (실서비스 전에 바꿀 것)

공부와 테스트 편의를 위해 일부러 둔 설정입니다.

| 항목 | 현재 | 실서비스 |
|---|---|---|
| CSRF | 꺼짐 (Postman 테스트 편의) | 켜기 → [03-10](docs/03-security-config.md#10-csrf) |
| 로그인 실패 메시지 | 아이디 없음 / 비밀번호 틀림 구분 | 아이디 존재 여부가 드러나지 않게 같은 문구 사용 |
| 로그 | 인증 시도 시 입력값까지 로그 출력, 시큐리티 DEBUG | 민감 정보 로그 제거, 로그 레벨 낮추기 |
| 세션 시간 | 60초 | 서비스에 맞게 (기본 30분) |
| 시도 제한 저장소 | 서버 메모리 (재시작 시 초기화, 서버 간 공유 안 됨) | Redis 등 공용 저장소 |
| `/user/{id}` | 로그인한 누구나 다른 회원 조회 가능 | 본인 또는 관리자만 |
| DB 접속 정보 | `application-local.yml`에 직접 작성 | 환경 변수 또는 git에 올리지 않는 설정 파일 |
