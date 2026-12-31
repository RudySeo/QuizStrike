import type { CSSProperties } from "react";
import type { BoardCell, Difficulty, MatchState, QuizResultType } from "../../../lib/quizStrikeApi";
import styles from "./GamePlay.module.css";

export const difficultyLabels: Record<Difficulty, string> = {
  HARDEST: "최상", HARD: "상", MEDIUM: "중", EASY: "하",
};

const resultLabels: Record<QuizResultType, string> = {
  SOLVING: "풀이 중",
  BEST: "BEST",
  GOOD: "GOOD",
  WRONG_LIMIT: "오답 한도",
  TIMEOUT: "시간 초과",
  GIVE_UP: "포기",
};

function cellStatus(cell: BoardCell) {
  if (cell.myResultType) return resultLabels[cell.myResultType];
  if (cell.status === "SOLVED") return "정답자 발생";
  if (cell.status === "UNSOLVED") return "풀이 종료";
  return "선택 가능";
}

type GameBoardProps = Pick<MatchState, "board" | "quizCount"> & {
  blocked: boolean;
  onSelect: (matchQuizId: number) => void;
};

export function GameBoard({ board, quizCount, blocked, onSelect }: GameBoardProps) {
  const columns = Math.sqrt(quizCount);
  return (
    <section className={styles.panel} aria-labelledby="board-title">
      <div className={styles.panelHeading}>
        <h2 id="board-title">퀴즈 보드</h2>
        <ul className={styles.legend} aria-label="난이도">
          {Object.entries(difficultyLabels).map(([difficulty, label]) => (
            <li key={difficulty} data-difficulty={difficulty}><span aria-hidden="true" />{label}</li>
          ))}
        </ul>
      </div>
      <div className={styles.board} style={{ "--columns": columns } as CSSProperties}>
        {[...board].sort((first, second) => first.boardPosition - second.boardPosition).map((cell) => {
          const failed = cell.myResultType === "WRONG_LIMIT" || cell.myResultType === "TIMEOUT" || cell.myResultType === "GIVE_UP";
          const solved = cell.status === "SOLVED";
          const status = cellStatus(cell);
          return (
            <button
              key={cell.boardPosition}
              type="button"
              className={styles.cell}
              data-difficulty={cell.difficulty}
              data-unavailable={failed || cell.status === "UNSOLVED" ? "" : undefined}
              data-solved={solved ? "" : undefined}
              data-match-quiz-id={cell.matchQuizId}
              disabled={blocked || cell.status !== "OPEN" || cell.myResultType !== null}
              aria-label={`${cell.boardPosition}번 문제, 난이도 ${difficultyLabels[cell.difficulty]}, ${status}, ${cell.solvingCount}명 풀이 중`}
              title={status}
              onClick={() => onSelect(cell.matchQuizId)}
            >
              <span>{cell.boardPosition}</span>
              {(failed || cell.status === "UNSOLVED" || solved) && (
                <span className={styles.cellMark} aria-hidden="true">{failed || cell.status === "UNSOLVED" ? "×" : "✓"}</span>
              )}
              <span className={styles.solvingDots} aria-hidden="true">
                {Array.from({ length: cell.solvingCount }, (_, index) => <span key={index} />)}
              </span>
            </button>
          );
        })}
      </div>
    </section>
  );
}
