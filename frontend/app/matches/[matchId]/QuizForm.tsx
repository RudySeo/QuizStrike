import { type FormEvent, useEffect, useRef, useState } from "react";
import button from "../../../components/Button.module.css";
import { difficultyLabels, type ActiveQuiz, type AnswerAttempt } from "../../../lib/quizStrikeApi";
import styles from "./GamePlay.module.css";

export type SubmitOutcome = "done" | "retry" | "rejected";

type QuizFormProps = {
  quiz: ActiveQuiz;
  seconds: number;
  busy: boolean;
  onSubmit: (attempt: AnswerAttempt) => Promise<SubmitOutcome>;
  onGiveUp: () => void;
};

export function QuizForm({ quiz, seconds, busy, onSubmit, onGiveUp }: QuizFormProps) {
  const input = useRef<HTMLInputElement>(null);
  const [answer, setAnswer] = useState("");
  const [retryAttempt, setRetryAttempt] = useState<AnswerAttempt | null>(null);
  const normalized = answer.replace(/\s/gu, "").toLowerCase();
  const disabled = busy || seconds === 0;

  useEffect(() => { input.current?.focus(); }, []);

  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (disabled || (!retryAttempt && !normalized)) return;
    const attempt = retryAttempt ?? { attemptNo: quiz.nextAttemptNo, answer: normalized };
    const outcome = await onSubmit(attempt);
    setRetryAttempt(outcome === "retry" ? attempt : null);
    if (outcome === "done") {
      setAnswer("");
      input.current?.focus();
    }
  }

  return (
    <section className={styles.panel} aria-labelledby="quiz-title">
      <div className={styles.panelHeading}>
        <span className={styles.difficultyTag} data-difficulty={quiz.difficulty}>난이도 {difficultyLabels[quiz.difficulty]}</span>
        <div className={styles.quizTime} data-urgent={seconds <= 10 ? "" : undefined}>
          <span>이번 문제 남은 시간</span>
          <strong role="timer" aria-label="이번 문제 남은 시간">{seconds}초</strong>
        </div>
      </div>
      <h2 id="quiz-title" className={styles.question}>{quiz.question}</h2>
      <form method="post" onSubmit={send} className={styles.answerForm} aria-busy={busy}>
        <div className={styles.answerHeading}>
          <label htmlFor="quiz-answer">답변</label>
          <span id="quiz-attempts">남은 기회 <strong>{3 - quiz.wrongCount}회</strong></span>
        </div>
        <input
          id="quiz-answer"
          ref={input}
          value={answer}
          readOnly={disabled || retryAttempt !== null}
          autoComplete="off"
          aria-describedby="quiz-attempts"
          placeholder="정답을 입력해 주세요"
          onChange={(event) => setAnswer(event.target.value)}
        />
        <div className={styles.formActions}>
          <button type="submit" className={`${button.button} ${button.primary}`} disabled={disabled || (!retryAttempt && !normalized)}>
            {retryAttempt ? "같은 답변 다시 제출" : "답변 제출"}
          </button>
          <div className={styles.giveUp}>
            <button type="button" className={`${button.button} ${button.secondary}`} aria-describedby="give-up-note" disabled={disabled} onClick={onGiveUp}>
              이번 문제 포기
            </button>
            <p id="give-up-note">포기하면 보드로 돌아가며, 이 문제는 다시 선택할 수 없어요.</p>
          </div>
        </div>
      </form>
    </section>
  );
}
