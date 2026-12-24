# QuizStrike ERD


## Database Design Rules
- 이 문서는 QuizStrike의 데이터베이스 설계 기준이다.
- 실제 엔티티는 다음 6개이다.
    - Player
    - Match
    - MatchParticipant
    - Quiz
    - MatchQuiz
    - QuizResult

- 다음 6개 항목은 Kotlin Enum으로 관리한다.
    - MaxPlayers
    - QuizCount
    - MatchStatus
    - QuizDifficulty
    - MatchQuizStatus
    - QuizResultType

- Enum은 별도의 데이터베이스 테이블로 생성하지 않는다.
- ERD의 데이터 타입은 애플리케이션 타입을 포함한
  논리적 설계를 표현한다.
- 실제 MySQL 컬럼 타입과 제약 조건은 구현 전에 검토한다.
- 엔티티명, 컬럼명, 관계, Enum 값을 임의로 변경하지 않는다.
- 요구사항과 ERD가 충돌하면 개발자에게 알린다.
- 설계 변경이 필요한 경우 개발자의 승인을 받는다.

## Database Schema
```mermaid
erDiagram
    direction LR

    Player {
        Long id PK
        String nickname UK
        String passwordHash
    }

    Match {
        Long id PK
        Long hostPlayerId FK
        enum MaxPlayers 
        enum QuizCount 
        enum MatchStatus 
        datetime startedAt
        datetime endedAt
        datetime createdAt
    }

    MatchParticipant {
        Long id PK
        Long matchId FK
        Long playerId FK
        int score
        datetime createdAt
    }

    Quiz {
        Long id PK
        String question
        String answer
        enum QuizDifficulty
    }

    MatchQuiz {
        Long id PK
        Long matchId FK
        Long quizId FK
        int boardPosition
        enum MatchQuizStatus
        datetime solvedAt
    }

    QuizResult {
        Long id PK
        Long matchQuizId FK
        Long matchParticipantId FK
        int wrongCount
        enum QuizResultType 
        int earnedScore
        datetime startedAt
        
    }

    MaxPlayers {
        enum TWO_2
        enum FOUR_4
        enum EIGHT_8
    }

    QuizCount {
        enum NINE_9
        enum TWENTY_FIVE_25
        enum FORTY_NINE_49
        enum EIGHTY_ONE_81
    }

    MatchStatus {
        enum WAITING
        enum RUNNING
        enum FINISHED
    }

    QuizDifficulty {
        enum EASY
        enum MEDIUM
        enum HARD
        enum HARDEST
    }

    MatchQuizStatus {
        enum OPEN
        enum SOLVED
        enum UNSOLVED
    }

    QuizResultType {
        enum SOLVING
        enum BEST
        enum GOOD
        enum WRONG_LIMIT
        enum TIMEOUT
        enum GIVE_UP
    }

    Player ||--o{ MatchParticipant : ""
    Match ||--o{ MatchParticipant : ""
    Player ||--o{ Match : ""
    Match ||--o{ MatchQuiz : ""
    Quiz ||--o{ MatchQuiz : ""
    MatchQuiz ||--o{ QuizResult : ""
    MatchParticipant ||--o{ QuizResult : ""

    style Player fill:#DBEAFE,stroke:#2563EB,color:#1E3A8A
    style MatchParticipant fill:#DBEAFE,stroke:#2563EB,color:#1E3A8A
    style Match fill:#EDE9FE,stroke:#7C3AED,color:#4C1D95
    style Quiz fill:#DCFCE7,stroke:#16A34A,color:#14532D
    style MatchQuiz fill:#FFEDD5,stroke:#EA580C,color:#9A3412
    style QuizResult fill:#FCE7F3,stroke:#DB2777,color:#831843

    style MaxPlayers fill:#F3E8FF,stroke:#9333EA,color:#581C87
    style QuizCount fill:#F3E8FF,stroke:#9333EA,color:#581C87
    style MatchStatus fill:#F3E8FF,stroke:#9333EA,color:#581C87
    style MatchQuizStatus  fill:#F3E8FF,stroke:#9333EA,color:#581C87
    style QuizDifficulty fill:#F3E8FF,stroke:#9333EA,color:#14532D
    style QuizResultType fill:#F3E8FF,stroke:#9333EA,color:#581C87
```

## 보드 위치와 출제 이력

- `MatchQuiz.boardPosition`은 1부터 매치의 문제 수까지의 칸 번호다.
- 문제를 교체하면 같은 칸 번호로 새 `MatchQuiz`를 추가한다. 각 칸에서 ID가 가장 큰 출제를 보드에 표시하고, 이전 출제와 풀이 결과는 기존 ID에 연결한다.
- 같은 매치에서 동일한 `Quiz`를 두 번 출제할 수 없으므로 `(matchId, quizId)`는 유니크다.
- 참가자는 매치별로 한 번만 등록하며, 같은 출제에 대한 참가자의 풀이 결과는 한 건만 저장한다. `(matchId, playerId)`와 `(matchQuizId, matchParticipantId)`는 각각 유니크다.
