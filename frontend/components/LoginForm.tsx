"use client";

import { useRouter } from "next/navigation";
import type { FormEvent } from "react";
import button from "./Button.module.css";
import styles from "./LoginForm.module.css";

export function LoginForm() {
  const router = useRouter();

  function openLobby(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    router.push("/");
  }

  return (
    <form className={styles.form} method="post" onSubmit={openLobby} aria-describedby="login-preview">
      <label className={styles.field}>
        닉네임
        <input type="text" placeholder="예시 닉네임 입력" required />
      </label>
      <label className={styles.field}>
        비밀번호
        <input type="password" placeholder="예시 비밀번호 입력" autoComplete="off" required />
      </label>
      <button type="submit" className={`${button.button} ${button.primary}`}>로그인</button>
    </form>
  );
}
