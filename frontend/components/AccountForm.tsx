"use client";

import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";
import { apiErrorMessage, getMatchState, logIn, signUp } from "../lib/quizStrikeApi";
import { usePlayerSession } from "./PlayerSession";
import button from "./Button.module.css";
import styles from "./AccountForm.module.css";

async function destinationAfterLogin(matchId?: string) {
  if (!matchId) return "/";
  try {
    await getMatchState(matchId, AbortSignal.timeout(3000));
    return `/matches/${matchId}`;
  } catch {
    // 게임방이 닫혔거나 접근할 수 없는 경우에도 로그인은 완료한다.
    return "/";
  }
}

export function AccountForm({ mode, resumeMatchId }: { mode: "login" | "signup"; resumeMatchId?: string }) {
  const router = useRouter();
  const { setPlayer } = usePlayerSession();
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const registering = mode === "signup";
  const actionLabel = registering ? "회원가입" : "로그인";
  const pendingLabel = registering ? "가입 중…" : "로그인 중…";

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
      const authenticate = registering ? signUp : logIn;
      const player = await authenticate(nickname, String(form.get("password") ?? ""));
      const destination = await destinationAfterLogin(resumeMatchId);
      setPlayer(player);
      router.replace(destination);
      return;
    } catch (error) {
      const message = registering
        ? "회원가입을 완료하지 못했어요. 잠시 후 다시 시도해 주세요."
        : "로그인할 수 없어요. 잠시 후 다시 시도해 주세요.";
      setErrorMessage(apiErrorMessage(error, message));
      setSubmitting(false);
    }
  }

  return (
    <form className={styles.form} method="post" onSubmit={submit} aria-busy={submitting}>
      <div className={styles.field}>
        <label htmlFor="account-nickname">닉네임</label>
        <input id="account-nickname" name="nickname" type="text" placeholder="닉네임 입력" autoComplete="username" required />
      </div>
      <div className={styles.field}>
        <label htmlFor="account-password">비밀번호</label>
        <input
          id="account-password"
          name="password"
          type="password"
          placeholder="비밀번호 입력"
          autoComplete={registering ? "new-password" : "current-password"}
          minLength={15}
          maxLength={128}
          required
          aria-describedby={registering ? "password-length" : undefined}
        />
        {registering && <p className={styles.hint} id="password-length">15~128자로 입력해 주세요.</p>}
      </div>
      {errorMessage && <p role="alert" className="error-message">{errorMessage}</p>}
      <button type="submit" className={`${button.button} ${button.primary}`} disabled={submitting}>
        {submitting ? pendingLabel : actionLabel}
      </button>
    </form>
  );
}
