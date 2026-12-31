"use client";

import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";
import { apiErrorMessage, logIn } from "../lib/quizStrikeApi";
import { usePlayerSession } from "./PlayerSession";
import button from "./Button.module.css";
import styles from "./LoginForm.module.css";

export function LoginForm() {
  const router = useRouter();
  const { setPlayer } = usePlayerSession();
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    const form = new FormData(event.currentTarget);
    const nickname = String(form.get("nickname") ?? "").trim();
    if (!nickname || nickname.length > 50) {
      setErrorMessage("닉네임은 1~50자로 입력해 주세요.");
      return;
    }

    setErrorMessage(null);
    setSubmitting(true);
    try {
      const player = await logIn(nickname, String(form.get("password") ?? ""));
      setPlayer(player);
      router.replace("/");
      return;
    } catch (error) {
      setErrorMessage(apiErrorMessage(error, "로그인할 수 없어요. 잠시 후 다시 시도해 주세요."));
      setSubmitting(false);
    }
  }

  return (
    <form className={styles.form} method="post" onSubmit={submit} aria-busy={submitting}>
      <label className={styles.field}>
        닉네임
        <input name="nickname" type="text" placeholder="닉네임 입력" autoComplete="username" required />
      </label>
      <label className={styles.field}>
        비밀번호
        <input name="password" type="password" placeholder="비밀번호 입력" autoComplete="current-password" minLength={15} maxLength={128} required />
      </label>
      {errorMessage && <p role="alert" className="error-message">{errorMessage}</p>}
      <button type="submit" className={`${button.button} ${button.primary}`} disabled={submitting}>
        {submitting ? "로그인 중…" : "로그인"}
      </button>
    </form>
  );
}
