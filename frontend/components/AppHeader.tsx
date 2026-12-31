"use client";

import Link from "next/link";
import { usePlayerSession } from "./PlayerSession";
import styles from "./AppHeader.module.css";

export function AppHeader() {
  const { session } = usePlayerSession();
  return (
    <header className={styles.header}>
      <div className={`page ${styles.inner}`}>
        <Link href="/" className={styles.brand} aria-label="QuizStrike 홈">
          <span className={styles.mark} aria-hidden="true">Q</span>
          <span>Quiz<span className={styles.accent}>Strike</span></span>
        </Link>
        <nav aria-label="주 메뉴" className={styles.navigation}>
          <Link href="/">게임방</Link>
          {session.status === "authenticated" ? (
            <span className={styles.nickname} title={session.player.nickname}>{session.player.nickname}</span>
          ) : session.status !== "loading" && (
            <Link href="/login" className={styles.signIn}>로그인</Link>
          )}
        </nav>
      </div>
    </header>
  );
}
