# QuizStriker

실시간 주관식 퀴즈 쟁탈전 백엔드의 **초기 프로젝트 템플릿**입니다.

## 기술 스택
- Kotlin 2.3.21 / JDK 25 LTS
- Spring Boot 4.0.10 / Spring Web MVC
- Spring Data JPA / MySQL 8.4
- Gradle 9.3.0 Kotlin DSL / Docker Compose



## 로컬 인증 설정

`JWT_SIGNING_KEY`에 `openssl rand -base64 32`로 생성한 값을 로컬 환경 변수로 지정합니다.
로컬 HTTP에서 API를 호출할 때는 `AUTH_COOKIE_SECURE=false`를 사용합니다. HTTPS에서는 기본값인 `true`를 사용합니다.

1. `GET /api/csrf`로 CSRF 쿠키와 응답의 `headerName`, `token`을 받습니다.
2. 해당 헤더와 함께 `POST /api/players`에 `nickname`, `password`를 보내면 가입과 로그인이 이루어집니다.
   기존 계정은 같은 입력값을 `POST /api/players/login`에 보냅니다.
3. 브라우저는 24시간 동안 인증 쿠키를 전송합니다. 같은 출처의 게임 API 요청에서 쓰기 작업에 CSRF 헤더를 포함합니다.
