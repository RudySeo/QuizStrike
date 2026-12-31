import type { FormEvent, RefObject } from "react";
import { type MatchFilters, playerOptions, quizOptions } from "../lib/quizStrikeApi";
import button from "./Button.module.css";
import styles from "./CreateMatchDialog.module.css";

type CreateMatchDialogProps = {
  dialog: RefObject<HTMLDialogElement | null>;
  filters: MatchFilters;
  submitting: boolean;
  error: string | null;
  onCreate: (filters: MatchFilters) => Promise<void>;
};

export function CreateMatchDialog({ dialog, filters, submitting, error, onCreate }: CreateMatchDialogProps) {
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const maxPlayers = playerOptions.find((option) => String(option) === form.get("maxPlayers"));
    const quizCount = quizOptions.find((option) => String(option) === form.get("quizCount"));
    if (maxPlayers && quizCount) void onCreate({ maxPlayers, quizCount });
  }

  return (
    <dialog
      ref={dialog}
      className={styles.dialog}
      aria-labelledby="create-match-title"
      onCancel={(event) => { if (submitting) event.preventDefault(); }}
    >
      <form method="dialog" className={styles.form} onSubmit={submit} aria-busy={submitting}>
        <h2 id="create-match-title">게임방 만들기</h2>
        <label>
          최대 인원
          <select name="maxPlayers" defaultValue={filters.maxPlayers}>
            {playerOptions.map((option) => <option key={option} value={option}>{option}인</option>)}
          </select>
        </label>
        <label>
          문제 수
          <select name="quizCount" defaultValue={filters.quizCount}>
            {quizOptions.map((option) => <option key={option} value={option}>{option}문제</option>)}
          </select>
        </label>
        {error && <p role="alert" className="error-message">{error}</p>}
        <div className={styles.actions}>
          <button type="button" className={`${button.button} ${button.secondary}`} onClick={() => dialog.current?.close()} disabled={submitting}>취소</button>
          <button type="submit" className={`${button.button} ${button.primary}`} disabled={submitting}>
            {submitting ? "만드는 중…" : "만들기"}
          </button>
        </div>
      </form>
    </dialog>
  );
}
