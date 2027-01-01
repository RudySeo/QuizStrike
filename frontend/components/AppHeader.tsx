"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useState } from "react";
import { apiErrorMessage, logOut } from "../lib/quizStrikeApi";
import { usePlayerSession } from "./PlayerSession";
import styles from "./AppHeader.module.css";

export function AppHeader() {
  const { session, setPlayer } = usePlayerSession();
  const pathname = usePathname();
  const router = useRouter();
  const [signingOut, setSigningOut] = useState(false);
  const [signOutError, setSignOutError] = useState<string | null>(null);

  async function signOut() {
    if (signingOut) return;
    setSigningOut(true);
    setSignOutError(null);
    try {
      await logOut();
      const matchId = /^\/matches\/([1-9][0-9]{0,18})$/.exec(pathname)?.[1];
      setPlayer(null);
      router.replace(matchId ? `/login?resumeMatch=${matchId}` : "/login");
    } catch (error) {
      setSignOutError(apiErrorMessage(error, "로그아웃하지 못했어요. 다시 시도해 주세요."));
    } finally {
      setSigningOut(false);
    }
  }

  return (
    <header className={styles.header}>
      <div className={`page ${styles.inner}`}>
        <Link href="/" className={styles.brand} aria-label="QuizStrike 홈">
          <span className={styles.mark} aria-hidden="true">Q</span>
          <span>Quiz<span className={styles.accent}>Strike</span></span>
        </Link>
        <nav aria-label="주 메뉴" className={styles.navigation}>
          <Link href="/" aria-current={pathname === "/" ? "page" : undefined}>게임방</Link>
          {session.status === "authenticated" && !pathname.startsWith("/matches/") && (
            <Link href="/statistics" aria-current={pathname === "/statistics" ? "page" : undefined}>내 전적</Link>
          )}
          {session.status === "authenticated" ? (
            <div className={styles.account}>
              <span className={styles.nickname} title={session.player.nickname}>{session.player.nickname}</span>
              <button type="button" className={styles.signOut} onClick={() => void signOut()} disabled={signingOut}>
                {signingOut ? "로그아웃 중…" : "로그아웃"}
              </button>
            </div>
          ) : session.status !== "loading" && (
            <Link href="/login" className={styles.signIn}>로그인</Link>
          )}
        </nav>
      </div>
      {session.status === "authenticated" && signOutError && (
        <p className={`page error-message ${styles.error}`} role="alert">{signOutError}</p>
      )}
    </header>
  );
}
