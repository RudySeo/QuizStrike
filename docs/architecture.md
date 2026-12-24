
# QuizStrike - Architecture

## 1. Architecture Overview

QuizStrike는 다음 아키텍처를 기반으로 개발한다.

- System Architecture: Monolithic Architecture
- Application Architecture: Layered Architecture
- Package Structure: Package by Domain
- Design Approach: Domain Model

DDD의 개념을 활용하여 비즈니스 도메인 중심으로 설계한다.

모든 DDD 패턴을 적용하는 것을 목표로 하지 않으며,
프로젝트의 요구사항과 복잡도에 따라 필요한 개념을 적용한다.

## 2. Architecture Goals

- 비즈니스 도메인별 책임을 명확하게 구분한다.
- 비즈니스 로직과 기술적인 구현 로직을 분리한다.
- 도메인 내부의 응집도를 높인다.
- 도메인 간 불필요한 결합도를 낮춘다.
- 데이터 정합성과 트랜잭션의 일관성을 유지한다.
- 비즈니스 로직을 독립적으로 테스트할 수 있도록 설계한다.
- 유지보수와 기능 확장이 가능한 구조를 유지한다.
- 현재 요구사항에 필요하지 않은 과도한 설계를 피한다.

## 3. System Architecture

### Monolithic Architecture

- 하나의 Spring Boot 애플리케이션으로 구성한다.
- 하나의 MySQL 데이터베이스를 사용한다.
- 도메인별 기능은 패키지 단위로 분리한다.
- 도메인 간 통신은 애플리케이션 내부의 메서드 호출을 사용한다.
- 하나의 비즈니스 행위에 필요한 데이터 변경은
  로컬 트랜잭션으로 처리한다.
- 명확한 필요성이 확인되기 전까지 MSA로 분리하지 않는다.

### Selection Reason

- 게임 상태, 풀이 결과, 점수 변경 간의 정합성이 중요하다.
- 여러 데이터 변경을 하나의 트랜잭션으로 처리할 수 있다.
- 분산 트랜잭션과 서비스 간 네트워크 통신을 줄일 수 있다.
- 개발, 테스트, 배포 및 운영 복잡도를 낮출 수 있다.

### Trade-off

- 애플리케이션 전체가 하나의 배포 단위를 가진다.
- 특정 기능만 독립적으로 배포하기 어렵다.
- 도메인 간 의존 관계가 복잡해질 수 있다.
- 도메인별 책임과 접근 범위를 명확하게 관리해야 한다.

## 4. Package Structure

도메인 중심의 패키지 구조를 사용한다.

각 도메인 내부에서 Controller, Service, Domain,
Repository, DTO를 역할에 따라 분리한다.

quizstrike/
├── player/
│   ├── controller/
│   ├── service/
│   ├── domain/
│   ├── repository/
│   └── dto/
│
├── match/
│   ├── controller/
│   ├── service/
│   ├── domain/
│   ├── repository/
│   └── dto/
│
├── quiz/
│   ├── controller/
│   ├── service/
│   ├── domain/
│   ├── repository/
│   └── dto/
│
├── statistics/
│   ├── controller/
│   ├── service/
│   ├── repository/
│   └── dto/
│
└── global/
├── config/
├── exception/
└── response/

위 패키지 구조는 기본 설계 방향이다.

실제 기능 구현에 필요한 패키지만 생성하며,
사용하지 않는 패키지와 클래스를 미리 생성하지 않는다.

## 5. Domain Boundaries

### 5.1 Player Domain

플레이어 자체의 정보와 식별을 관리하는 도메인이다.

Entities:

- Player

Responsibilities:

- 플레이어 정보 관리
- 닉네임 관리
- 플레이어 식별
- 플레이어 관련 비즈니스 규칙 검증

#### 회원가입 및 JWT 인증

- `POST /api/players`는 닉네임과 비밀번호로 플레이어를 생성한다. 비밀번호는 Spring Security의
  PBKDF2-HMAC-SHA256 해시로 저장한다. 동시 가입 시 닉네임 중복은 DB 유니크 제약으로 처리한다.
- 가입 트랜잭션이 커밋되거나 `POST /api/players/login`에서 비밀번호 검증에 성공하면
  플레이어 ID를 `sub`에 담은 24시간 유효 JWT를 발급한다.
- JWT는 `QUIZSTRIKE_ACCESS` HttpOnly 쿠키로 전달한다. SameSite=Lax를 사용하며
  HTTPS 환경은 Secure 속성을 적용한다. 만료 후에는 다시 로그인한다.
- Spring Security는 서명, 발급자, 만료, 플레이어 ID를 검증한다. 인증 저장소 조회 없이
  서버의 검증 키로 처리하고, Controller는 인증된 플레이어 ID를 Service에 전달한다.
  방장 여부, 참가 여부, 풀이 소유권은 각 Service에서 검증한다.
- JWT 인증 결과는 요청 속성에 저장한다. 쿠키로 전송된 JWT로 인증한 뒤에도
  쓰기 요청에 CSRF 검사가 적용되도록 JWT 인증 필터와 CSRF 필터를 구성한다.
- 클라이언트는 같은 출처의 `GET /api/csrf`에서 받은 CSRF 토큰을 응답에 명시된 헤더로 전송한다.
  회원가입과 로그인 및 게임 상태를 바꾸는 요청에 이 헤더를 사용한다.
  CSRF 토큰 저장에는 별도의 쿠키를 사용한다.
- 서버 상태와 방 목록은 공개한다. 게임방 생성·입장·시작과 문제 풀이에는 인증이 필요하다.

### 5.2 Match Domain

게임방 생성부터 게임 종료까지 게임 진행을 관리하는 도메인이다.

Entities:

- Match
- MatchParticipant
- MatchQuiz
- QuizResult

Responsibilities:

- 게임방 생성
- 게임방 입장 및 퇴장
- 게임방 상태 관리
- 게임 시작 및 종료
- 게임 참가자 관리
- 퀴즈 출제 및 교체
- 퀴즈 선택 및 풀이
- 정답 및 오답 처리
- BEST 및 GOOD 선정
- 점수 지급
- 게임 순위 계산

MatchQuiz와 QuizResult는 원본 퀴즈 자체가 아닌
특정 게임에서 발생하는 데이터를 관리하므로
Match Domain에 포함한다.

같은 도메인에 속한 모든 Entity를
하나의 Aggregate로 간주하지 않는다.

Aggregate의 범위는 데이터 일관성과
비즈니스 규칙을 기준으로 결정한다.

### 5.3 Quiz Domain

게임에서 사용하는 원본 퀴즈를 관리하는 도메인이다.

Entities:

- Quiz

Responsibilities:

- 원본 퀴즈 관리
- 문제 및 정답 관리
- 퀴즈 난이도 관리
- 난이도별 출제 대상 조회

특정 게임의 진행 상태와 플레이어의 풀이 결과는
Quiz Domain에서 관리하지 않는다.

#### 초기 퀴즈 출제

- QuizCount가 게임방 유형별 난이도 배분을 관리하고 QuizRepository는 난이도별 무작위 후보를 조회한다.
- 난이도마다 RAND()와 조회 개수 제한을 적용하여 필요한 원본 퀴즈만 조회한다. RAND()의 정렬 비용과 인덱스 적용 여부는 이후 성능 측정에서 검토한다.
- MatchQuizService는 초기 출제 대상을 무작위로 섞어 1부터 시작하는 보드 위치를 지정하고 OPEN 상태의 MatchQuiz를 준비한다.
- 난이도별 출제 개수가 부족하면 예외를 발생시킨다. 초기 보드 준비는 읽기 전용 작업이며, 게임 시작 트랜잭션에서 준비된 MatchQuiz 저장과 Match 상태 변경을 함께 처리한다.
- 난이도별 조회 결과를 합쳐도 동일한 원본 퀴즈가 초기 보드에서 중복되지 않으며, 저장 시 기존 (match_id, quiz_id) 유니크 제약으로 중복 출제를 방지한다.

### 5.4 Statistics

기존 게임 및 퀴즈 데이터를 기반으로
통계를 조회하는 기능 영역이다.

Responsibilities:

- 퀴즈별 출제 횟수 조회
- 퀴즈별 성공률 및 실패율 조회
- 플레이어별 게임 참여 횟수 조회
- 플레이어별 난이도별 통계 조회

초기에는 별도의 통계 Entity와 테이블을 생성하지 않는다.

통계 조회 성능에 문제가 발생하는 경우
실제 측정 결과를 기반으로 집계 테이블이나 캐싱을 검토한다.

### 5.5 Global

애플리케이션 전반에서 공통으로 사용하는
기술적인 기능을 관리한다.

Responsibilities:

- Spring 설정
- 공통 예외 처리
- 공통 응답 구조
- 공통 기술 설정

특정 도메인의 비즈니스 로직을 포함하지 않는다.

단순히 여러 곳에서 사용한다는 이유로
모든 코드를 Global에 배치하지 않는다.

## 6. Layered Architecture

각 도메인은 다음 계층으로 역할을 구분한다.

- Controller
- Service
- Domain
- Repository
- DTO

### 6.1 Controller

외부 요청을 받아 애플리케이션에 전달하는 역할을 가진다.

Responsibilities:

- HTTP 요청 및 응답 처리
- Request DTO 검증
- Service 호출
- Response DTO 반환

Rules:

- 비즈니스 로직을 직접 구현하지 않는다.
- Repository를 직접 호출하지 않는다.
- Entity를 API 응답으로 직접 반환하지 않는다.
- 트랜잭션을 관리하지 않는다.
- 게임 상태 변경이나 점수 계산을 직접 처리하지 않는다.

### 6.2 Service

하나의 비즈니스 행위를 수행하기 위한
애플리케이션 실행 흐름을 관리한다.

Responsibilities:

- 비즈니스 행위의 실행 순서 관리
- Repository를 통한 데이터 조회
- Domain 객체의 비즈니스 메서드 호출
- 도메인 간 협력 및 데이터 전달
- 트랜잭션 경계 관리
- 데이터 저장 및 변경 결과 처리
- 동시성 제어 및 원자적 SQL 실행 흐름 관리

Rules:

- 하나의 Service 메서드는 하나의 명확한
  비즈니스 행위를 수행한다.
- Domain 객체가 처리할 수 있는 비즈니스 규칙은
  Domain 객체에 위임한다.
- 여러 객체 또는 외부 데이터에 의존하는 규칙은
  Service에서 조정할 수 있다.
- 데이터 조회와 저장의 실행 흐름을 관리한다.
- Service 간 순환 의존성을 만들지 않는다.
- 트랜잭션의 범위를 명확하게 설정한다.
- 원자적 UPDATE 등의 DB 기반 동시성 제어는
  필요에 따라 Repository를 통해 수행한다.

### 6.3 Domain

비즈니스 규칙과 도메인 객체의 상태를 관리한다.

Responsibilities:

- Entity 및 Enum 관리
- 비즈니스 규칙 검증
- 도메인 객체의 상태 변경
- 도메인 객체의 데이터 일관성 유지
- 객체 자체의 유효성 검증

Rules:

- 비즈니스 로직을 가능한 한 Domain에 위치시킨다.
- Entity의 상태는 의미 있는 비즈니스 메서드를 통해 변경한다.
- 외부에서 Entity의 상태를 임의로 변경하지 않는다.
- 불필요한 public setter를 제공하지 않는다.
- Controller, Service, Repository에 의존하지 않는다.
- HTTP 요청 및 응답에 의존하지 않는다.
- 외부 API 및 메시지 전송을 직접 처리하지 않는다.
- 객체의 상태와 전달받은 값을 기반으로 규칙을 검증한다.
- 테스트하기 어려운 외부 의존성을 최소화한다.
- JPA Entity 매핑은 허용한다.

### 6.4 Repository

데이터베이스에 접근하고 데이터를 조회 및 변경하는
책임을 가진다.

Responsibilities:

- Entity 조회 및 저장
- 조회 조건 구현
- SQL 및 JPQL 실행
- 조건부 UPDATE 실행
- 데이터베이스 락 획득
- 통계 집계 쿼리 실행

Rules:

- 비즈니스 행위의 전체 실행 흐름을 관리하지 않는다.
- Controller를 통해 직접 호출되지 않는다.
- 실제 조회 조건에 적합한 쿼리를 작성한다.
- 불필요한 데이터 조회를 피한다.
- 인덱스와 실제 SQL 실행 방식을 고려한다.
- 락을 사용하는 쿼리는 잠금의 대상과 범위를 확인한다.
- 조건부 UPDATE는 영향을 받은 행의 수를 반환한다.
- JPA 벌크 연산 사용 시 영속성 컨텍스트의
  상태 불일치를 고려한다.

### 6.5 DTO

계층 및 외부 시스템 간 데이터 전달을 담당한다.

Responsibilities:

- API 요청 데이터 전달
- API 응답 데이터 전달
- 필요한 조회 결과 전달

Rules:

- Request DTO와 Response DTO를 구분한다.
- Entity를 API 응답으로 직접 노출하지 않는다.
- DTO에 핵심 비즈니스 로직을 작성하지 않는다.
- 게임방 생성, 목록 조회 및 게임 상태 응답은 MaxPlayers와 QuizCount의 Enum 이름을 사용한다. 예를 들어 생성 요청은 {"maxPlayers":"FOUR_4","quizCount":"TWENTY_FIVE_25"}이고 목록 조회 조건은 maxPlayers=FOUR_4&quizCount=TWENTY_FIVE_25이다.
- 입력 DTO는 필수 값의 Kotlin 타입을 명시한다. 공통 Jackson 설정에서 Enum 순번 숫자와 정수·문자열 간 자동 타입 변환 및 소수의 정수 변환을 거절하고, 값의 범위와 비즈니스 규칙은 Bean Validation 및 Service에서 검증한다.
- 클라이언트에 불필요한 데이터를 반환하지 않는다.
- 정답 제출 전에 원본 퀴즈의 정답을 노출하지 않는다.

## 7. Dependency Rules

기본적인 요청 처리 흐름은 다음과 같다.

Controller → Service → Repository
↓
Domain

- Controller는 Service를 호출한다.
- Service는 Domain과 Repository를 사용한다.
- Repository는 Domain Entity를 조회하고 저장한다.
- Domain은 Controller, Service, Repository에 의존하지 않는다.
- 상위 실행 계층을 하위 계층에서 역으로 호출하지 않는다.
- 계층 간 순환 의존성을 허용하지 않는다.

### Cross-Domain Dependency

- 다른 도메인의 내부 구현에 대한 직접적인 의존을 최소화한다.
- 다른 도메인의 기능이 필요한 경우 해당 도메인이 제공하는
  Service 또는 명확한 호출 경계를 사용한다.
- 다른 도메인의 Entity 상태를 외부에서 임의로 변경하지 않는다.
- 도메인 간 순환 의존성을 허용하지 않는다.
- 통계 등 읽기 전용 조회는 필요한 데이터를 JOIN할 수 있다.
- 단순한 조회를 위해 불필요한 Service 계층이나
  인터페이스를 추가하지 않는다.

## 8. Domain Model Rules

### 8.1 Business Method

Entity의 상태는 비즈니스 의미를 가진 메서드를 통해 변경한다.

권장 메서드 예시:

- Match.start()
- Match.finish()
- MatchParticipant.addScore()
- MatchQuiz.solve()
- QuizResult.increaseWrongCount()
- QuizResult.giveUp()

위 메서드는 설계 예시이며,
실제 메서드명과 파라미터는 요구사항에 따라 결정한다.

단순히 값을 변경하는 메서드보다
비즈니스 행위의 의도를 표현하는 메서드를 사용한다.

### 8.2 Business Validation

비즈니스 규칙의 책임은 다음과 같이 구분한다.

Domain:

- 객체 자체의 상태 검증
- 허용된 상태 전이 검증
- 값의 유효성 검증
- 객체가 수행할 수 있는 행위 검증

Service:

- 외부 데이터가 필요한 검증
- 여러 Entity 간 관계 검증
- 여러 Domain 객체의 실행 흐름 관리
- 트랜잭션 및 동시성 제어

Database:

- PK, FK, UNIQUE, NOT NULL 등의 제약 조건
- 원자적 데이터 변경
- 동시 요청에 대한 데이터 정합성 보장

Domain 검증만으로 동시 요청의
데이터 정합성이 보장된다고 가정하지 않는다.

### 8.3 State Transition

- Entity의 상태 변경은 정의된 비즈니스 규칙을 따른다.
- 허용되지 않은 상태 변경은 제한한다.
- 상태 변경에 필요한 조건을 검증한다.
- 상태 전이 규칙은 requirements.md와 erd.md를 참고한다.
- 확정되지 않은 상태 전이는 임의로 구현하지 않는다.

### 8.4 Time Management

- 비즈니스 로직에서 사용하는 시간은 서버 시간을 기준으로 한다.
- 시간에 의존하는 비즈니스 로직은 테스트 가능하게 설계한다.
- 필요한 경우 Service에서 현재 시간을 전달한다.
- 테스트에서 실제 시간이 경과하기를 기다리는 방식을 피한다.
- 클라이언트에서 전달한 시간만으로
  게임 종료 및 풀이 성공 여부를 판단하지 않는다.

## 9. Transaction and Concurrency

### 9.1 Transaction Management

- 트랜잭션은 기본적으로 Service 계층에서 관리한다.
- 하나의 비즈니스 행위를 구성하는 데이터 변경은
  필요한 경우 하나의 트랜잭션으로 처리한다.
- 예외 발생 시 관련 데이터가 정상적으로 롤백되어야 한다.
- 외부 네트워크 호출로 트랜잭션을 불필요하게 유지하지 않는다.
- 읽기 전용 작업은 필요에 따라 readOnly를 적용한다.
- 트랜잭션의 전파 및 격리 수준을 고려한다.

#### 게임방 목록 조회

- 읽기 전용 트랜잭션에서 인원, 문제 수, WAITING 상태를 조회 조건으로 사용한다.
- Match와 MatchParticipant를 LEFT JOIN하고 참가자 수를 COUNT하여 한 번의 SQL로 DTO Projection을 조회한다.
- 조회 시점의 게임방 상태와 참가자 수를 반환하며, 게임방 입장 시에는 상태와 정원을 다시 검증한다.

### 9.2 Concurrency Control

- 동시성 제어가 필요한 비즈니스 규칙을 먼저 정의한다.
- 여러 요청이 공유하는 데이터를 확인한다.
- 락의 대상, 범위 및 획득 순서를 검토한다.
- 기존 기술적 의사결정을 우선 참고한다.
- 조건부 UPDATE의 실행 결과를 확인한다.
- 중복 요청에 의한 상태 변경과 점수 중복 지급을 방지한다.
- 데드락과 락 대기 가능성을 고려한다.

#### 게임방 참가 상태 변경

- 게임방 생성, 입장, 퇴장은 @Transactional을 사용하며 MySQL의 기본 격리 수준인 REPEATABLE_READ를 따른다.
- 게임방 생성은 Player의 PK 행에 PESSIMISTIC_WRITE 락을 획득한 뒤 WAITING 또는 RUNNING 매치의 참가 여부를 조회하고, Match와 방장의 MatchParticipant를 함께 저장한다.
- 기존 게임방의 입장과 퇴장은 Match의 PK 행, 요청한 Player의 PK 행 순서로 PESSIMISTIC_WRITE 락을 획득한다. 같은 플레이어의 생성 및 입장 요청은 Player 락으로, 같은 게임방의 정원 검증과 참가 상태 변경은 Match 락으로 직렬화한다.
- 방장 이전 시 host_player_id의 FK 검사를 위해 새 방장의 Player 행에 공유 락이 필요하다. Match를 먼저 잠가 같은 게임방의 경쟁 요청이 Player 락을 보유한 상태로 Match 락을 기다리는 순환 대기를 방지한다.
- 각 기능은 Service 진입점에서 트랜잭션을 시작하고 필요한 락을 모두 획득한 이후 첫 일반 SELECT를 실행한다. REPEATABLE_READ에서 락을 획득하기 전에 일반 조회로 스냅샷을 생성하면 기존 참가자 수를 읽을 수 있다.
- 입장에서 WAITING 상태와 참가자 수를 검증하고 빈자리가 있으면 MatchParticipant를 저장한다. 이미 참가한 동일 대기방에 대한 입장 재요청은 기존 참가 정보를 반환한다.
- WAITING 상태에서 퇴장할 때 MatchParticipant를 삭제한다. 방장 퇴장 시 남은 참가자의 createdAt, ID 오름차순으로 다음 방장을 선정하고 변경 감지로 Match의 방장을 변경한다. 마지막 참가자 퇴장 시 외래 키 삭제 순서를 보장하기 위해 참가자 삭제를 Flush한 뒤 Match를 삭제하며, 두 삭제는 같은 트랜잭션에서 처리한다.
- 게임방 참가 상태를 변경하는 후속 기능도 Match 락을 먼저 획득하고, 필요한 경우 Player 락을 획득한 다음 참가 인원과 게임 상태를 검증한다.

#### 게임 시작

- 게임 시작은 Match의 PK 행에 PESSIMISTIC_WRITE 락을 획득한 뒤 방장, WAITING 상태와 정원 충족 여부를 검증한다.
- 같은 트랜잭션에서 초기 MatchQuiz를 저장하고 Match의 상태를 RUNNING으로 변경한다. 출제 부족이나 저장 실패가 발생하면 전체 변경을 롤백한다.
- 게임 시작 시각은 서버 Clock을 기준으로 UTC와 마이크로초 정밀도로 저장하며, 제출 마감은 시작 시각에 180초를 더해 계산한다.

#### 게임 상태 조회

- 읽기 전용 트랜잭션에서 참가자 목록, 현재 보드와 요청자의 풀이 결과를 DTO Projection으로 조회한다.
- 각 보드 위치에서 ID가 가장 큰 MatchQuiz만 표시한다. 현재 SOLVING 상태이고 개인 풀이 시간이 남은 결과만 풀이 인원에 포함하며, 게임 제출 마감 이후에는 풀이 인원을 0으로 표시한다.
- 서버 Clock과 제출 마감을 기준으로 남은 시간을 계산하고 공식 퀴즈 정답은 조회 응답에 포함하지 않는다.

#### 문제 선택 및 풀이

- 문제 선택과 정답 제출은 Match PK 행에 PESSIMISTIC_READ 락을 획득하고, 다음으로 요청자의 MatchParticipant 행에 PESSIMISTIC_WRITE 락을 획득한다. 같은 게임의 서로 다른 참가자와 문제를 병렬로 처리하며, 한 참가자의 풀이 시작, 오답 횟수 및 누적 점수 변경을 직렬화한다.
- 문제 선택은 추가로 MatchQuiz PK 행에 PESSIMISTIC_READ 락을 획득한다. 필요한 락을 모두 획득한 뒤 RUNNING 상태, 제출 마감, 참가자 여부, 기존 풀이, 최신 보드 위치 및 OPEN 상태를 검증하고 QuizResult를 생성한다. 첫 정답의 조건부 UPDATE와 신규 선택이 같은 문제의 행 락을 통해 조정된다.
- 기존 QuizResult와 SOLVING 결과의 존재 여부를 확인한 뒤 퀴즈당 하나, 참가자당 동시에 하나의 풀이만 생성한다. 기존의 유효한 SOLVING 풀이 재요청은 원래 시작 시각과 마감을 반환한다.
- 답변 제출은 서버 Servlet Filter 진입 시각을 기록하고, Match 락을 기다린 이후에도 기록된 수신 시각으로 개인 풀이와 게임 제출 마감을 검증한다.
- QuizResult별 시도 번호 1~3을 요청에 사용한다. 새로운 제출은 현재 제공된 다음 시도 번호를 사용하고, 재전송 시 동일 번호를 사용한다. 이미 처리된 번호는 wrongCount와 결과 상태로 식별하여 재채점이나 상태 변경 없이 현재 결과를 반환한다.
- 공식 정답과 제출 답변은 공백을 제거하고 영문 대소문자를 정규화하여 비교한다. 오답 기록 및 WRONG_LIMIT 변경은 Match와 MatchParticipant 락을 유지한 트랜잭션에서 처리한다.
- 유효한 정답은 MatchQuiz PK 및 OPEN 상태를 조건으로 SOLVED 상태를 원자적으로 UPDATE한다. 변경된 행이 1개이면 BEST를 확정하고, 0개이면 Locking Read로 현재 상태를 확인하여 SOLVED 상태의 기존 도전자에게 GOOD을 지급한다.
- 벌크 UPDATE 이후 해당 MatchQuiz Entity를 PESSIMISTIC_WRITE 락으로 refresh하여 REPEATABLE_READ의 기존 스냅샷 및 영속성 컨텍스트 상태 불일치를 해결한다. BEST 획득 시에는 조건부 UPDATE의 락 대기가 끝난 뒤 서버 Clock으로 solvedAt을 기록한다.
- BEST 또는 GOOD 확정, MatchQuiz 상태와 해결 시각, MatchParticipant 점수 증가를 하나의 트랜잭션에서 처리한다. 실패한 BEST 처리의 변경은 전체 롤백되며 다음 유효한 처리에서 BEST를 다시 확정할 수 있다. 기존 QuizResult에 연결된 MatchQuiz를 사용하여 보드 교체 이후에도 기존 도전의 결과를 처리한다.
- 게임 종료와 문제 교체 등 매치 전체 상태를 변경하는 이벤트는 Match에 PESSIMISTIC_WRITE 락을 획득하여 진행 중인 문제 선택 및 정답 처리와 조정한다.
- 타임아웃 및 게임 종료에서는 마감 이전에 수신된 유효한 제출의 처리가 완료된 뒤 남은 SOLVING 결과를 확정해야 한다. 이 시간 기반 이벤트와 진행 중 요청의 조정은 Phase 5에서 구현한다.

### 9.3 Domain and Database Consistency

Domain 중심 설계를 사용하더라도
모든 데이터 변경을 Entity 메서드로만 처리하지 않는다.

동시성 제어 또는 원자적 상태 변경이 필요한 경우
Repository의 조건부 UPDATE를 사용할 수 있다.

이 경우 다음 사항을 검증한다.

- 비즈니스 규칙 위반 여부
- 영향을 받은 행의 수
- 데이터베이스의 상태
- JPA 영속성 컨텍스트의 상태
- 트랜잭션 실패 시 롤백 여부

정확성과 데이터 정합성을 유지하는 것이
특정 설계 패턴을 적용하는 것보다 우선이다.

## 10. Exception Handling

- 비즈니스 예외와 시스템 예외를 구분한다.
- 비즈니스 규칙을 위반하면 적절한 예외로 처리한다.
- 예외는 발생 원인을 파악할 수 있도록 작성한다.
- 발생한 예외를 임의로 무시하지 않는다.
- 공통 예외 응답은 Global Exception Handler에서 처리한다.
- 내부 시스템 정보와 민감한 정보를 클라이언트에 노출하지 않는다.

## 11. Testing Architecture

### Unit Test

- Domain의 비즈니스 규칙을 검증한다.
- Entity의 상태 전이를 검증한다.
- 점수 계산과 게임 시작 조건을 검증한다.
- 가능한 경우 Spring Context 없이 테스트한다.

### Service Test

- 비즈니스 행위의 실행 흐름을 검증한다.
- Domain과 Repository 간의 협력을 검증한다.
- 정상 및 예외 상황을 검증한다.

### Integration Test

- 실제 데이터베이스와의 연동을 검증한다.
- JPA 매핑 및 쿼리를 검증한다.
- 트랜잭션과 롤백을 검증한다.
- 락과 동시성 제어는 실제 MySQL 환경에서 검증한다.

### Concurrency Test

- 게임방 최대 인원 초과 여부
- 동일 플레이어의 중복 참여 여부
- BEST 중복 선정 여부
- 오답 횟수 유실 여부
- 점수 중복 지급 여부
- 문제 교체 중복 실행 여부

테스트 패키지는 기본적으로
운영 코드의 도메인별 패키지 구조를 따른다.

## 12. Undecided Architecture

다음 기술적 사항은 아직 확정하지 않는다.

- 실시간 통신 방식: WebSocket, SSE, Polling
- 시간 기반 이벤트 처리 방식
- Redis 도입 여부
- 게임 상태 캐싱 방식
- 데이터베이스 마이그레이션 도구
- 세부 Aggregate 경계
- 배포 및 인프라 구성

해당 기능 구현 전에 요구사항과 대안을 검토한 후
개발자의 승인을 받아 결정한다.

기술을 사용하기 위한 목적으로
불필요한 의존성과 인프라를 추가하지 않는다.

## 13. Architecture Change Rules

- 기존 아키텍처를 임의로 변경하지 않는다.
- 새로운 패키지 및 계층이 필요한 이유를 설명한다.
- 기술 도입 전에 기존 구조로 해결할 수 있는지 검토한다.
- 변경에 따른 장점, 단점 및 영향 범위를 검토한다.
- 중요한 기술적 의사결정은 docs/decisions.md에 기록한다.
- 개발자의 승인 없이 확정된 설계를 변경하지 않는다.
