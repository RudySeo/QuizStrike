# QuizStriker

여러 플레이어가 같은 보드에서 주관식 퀴즈를 풀고 점수를 겨루는 실시간 게임의 백엔드입니다. 한 게임은 180초 동안 진행되며, 문제를 선택한 플레이어에게는 최대 30초의 풀이 시간이 주어집니다.

한 문제에서 처음으로 정답과 점수가 확정된 플레이어는 기본 점수의 2배(BEST)를 받습니다. BEST가 확정되기 전에 해당 문제를 선택한 플레이어도 제한 시간 안에 정답을 제출하면 기본 점수(GOOD)를 받을 수 있습니다.

## 구현 현황

- 플레이어 회원가입, 로그인, 내 정보 조회
- 게임방 생성, 목록 조회, 입장, 퇴장 및 방장 승계
- 게임 시작 시 난이도별 퀴즈 배치, 게임 상태와 참가자 점수 조회
- 문제 선택, 답변 제출, 오답 횟수 제한 및 BEST·GOOD 점수 반영

동시에 정답이 들어오면 서버는 출제 문제의 상태를 조건부 UPDATE로 변경합니다. 변경된 행 수를 기준으로 BEST를 판정하고, 풀이 결과와 점수는 같은 트랜잭션에서 반영합니다. 문제 교체, 게임 종료 처리, 통계는 [작업 계획](docs/tasks.md)에서 진행 상태를 확인할 수 있습니다.

## 기술 스택

| 구분 | 사용 기술 |
| --- | --- |
| 언어 및 런타임 | Kotlin 2.3.21, JDK 25 |
| 웹 및 인증 | Spring Boot 4.0.10, Spring Web MVC, Spring Security |
| 데이터 | Spring Data JPA, MySQL 8.4 (로컬 Docker Compose) |
| 빌드 및 테스트 | Gradle Wrapper 9.3.0, Gradle Kotlin DSL, JUnit, H2 |

## 로컬 실행

JDK 25와 Docker Compose를 준비한 뒤 저장소 루트에서 실행합니다.

```bash
# Docker Compose의 기본 로컬 개발 설정으로 MySQL을 시작합니다.
docker compose up -d --wait mysql

# 애플리케이션을 실행할 셸에 환경 변수를 설정합니다.
export DB_PASSWORD=quiz_dev_password
export JWT_SIGNING_KEY="$(openssl rand -base64 32)"
export AUTH_COOKIE_SECURE=false

./gradlew bootRun
```

Compose 기본값을 사용할 때 애플리케이션은 `localhost:3306`의 `quiz_striker` 데이터베이스에 `quiz_app`으로 접속합니다. Compose에서 DB 설정을 바꿨다면 애플리케이션의 `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`도 실제 접속 정보에 맞춥니다. `AUTH_COOKIE_SECURE=false`는 로컬 HTTP에서만 사용합니다. HTTPS 환경에서는 기본값인 `true`를 사용합니다.

서버가 뜨면 아래 명령으로 상태를 확인할 수 있습니다.

```bash
curl -fsS http://localhost:8080/api/health
```

게임을 시작하려면 `quizzes` 테이블에 방의 문제 수와 난이도별 배분을 충족하는 원본 퀴즈가 있어야 합니다. 새 DB에는 퀴즈가 자동으로 적재되지 않습니다. 배분 기준은 [요구사항 BR-04](docs/requirements.md#br-04-난이도별-문제-배분)를 참고하세요.

## Swagger UI로 API 테스트

로컬 실행에 필요한 환경 변수를 설정한 뒤 `API_DOCS_ENABLED=true ./gradlew bootRun`으로 실행합니다. [Swagger UI](http://localhost:8080/swagger-ui.html)와 [OpenAPI JSON](http://localhost:8080/v3/api-docs)을 확인할 수 있습니다.

1. `GET /api/csrf`에서 `Try it out`을 실행하고 응답의 `token`을 복사합니다. 상단 `Authorize`에서 `csrfHeader` 값에 붙여 넣습니다.
2. `POST /api/players`로 가입하거나 `POST /api/players/login`으로 로그인합니다. 인증 쿠키는 같은 출처의 브라우저 요청에 자동으로 포함되므로 `cookieAuth`를 수동으로 입력할 필요가 없습니다.
3. `GET /api/players/me`로 로그인 상태를 확인합니다. 쓰기 요청 전에 `GET /api/csrf`를 다시 호출해 `csrfHeader` 값을 갱신합니다. 예를 들어 `POST /api/matches`에 `{"maxPlayers":"TWO_2","quizCount":"NINE_9"}`를 보내 게임방을 만들 수 있습니다.

Swagger 문서는 기본적으로 비활성화되어 있습니다.

## API 사용 흐름

1. `GET /api/csrf`를 호출하고 응답의 CSRF 쿠키, `headerName`, `token`을 보관합니다.
2. CSRF 쿠키와 응답에 지정된 헤더를 함께 전송합니다. `nickname`, `password`로 `POST /api/players`에서 가입하거나 `POST /api/players/login`에서 로그인합니다. 두 API 모두 24시간 유효한 인증 쿠키를 발급합니다.
3. 인증 쿠키를 포함해 `GET /api/matches`로 게임방을 조회하거나 `POST /api/matches`로 방을 만듭니다. 이후 POST 요청에도 CSRF 쿠키와 헤더를 포함합니다.
4. `POST /api/matches/{matchId}/join`으로 입장합니다. 정원이 차면 방장이 `POST /api/matches/{matchId}/start`로 시작하고, 참가자는 `GET /api/matches/{matchId}/state`로 보드와 점수를 확인합니다.
5. `POST /api/matches/{matchId}/quizzes/{matchQuizId}/select`로 문제를 선택하고, 반환된 `quizResultId`를 사용해 `POST /api/matches/{matchId}/quiz-results/{quizResultId}/answers`로 답변을 제출합니다.

## 테스트

```bash
./gradlew test
./gradlew check
```

영속성 테스트는 기본적으로 H2를 사용합니다. 실제 MySQL 락과 트랜잭션 동작을 검증하려면 별도의 MySQL 테스트 스키마를 준비한 뒤 아래 환경 변수를 설정합니다. 테스트는 스키마와 데이터를 변경할 수 있습니다.

```bash
export QUIZSTRIKER_TEST_JDBC_URL='jdbc:mysql://localhost:3306/quiz_striker_test'
export QUIZSTRIKER_TEST_DB_USERNAME=quiz_test
# QUIZSTRIKER_TEST_DB_PASSWORD는 테스트 계정의 비밀번호로 설정합니다.
./gradlew test --rerun-tasks
```

## 프로젝트 문서

- [비즈니스 요구사항과 인수 조건](docs/requirements.md)
- [데이터베이스 설계 및 ERD](docs/erd.md)
- [아키텍처와 동시성 제어](docs/architecture.md)
- [작업 계획과 진행 상태](docs/tasks.md)
