import Link from "next/link";
import styles from "./AppHeader.module.css";

export function AppHeader() {
  return (
    <header className={styles.header}>
      <div className={`page ${styles.inner}`}>
        <Link href="/" className={styles.brand} aria-label="QuizStrike 홈">
          <span className={styles.mark} aria-hidden="true">Q</span>
          <span>Quiz<span className={styles.accent}>Strike</span></span>
        </Link>
        <nav aria-label="주 메뉴" className={styles.navigation}>
          <Link href="/">게임방</Link>
          <Link href="/login" className={styles.signIn}>로그인</Link>
        </nav>
      </div>
    </header>
  );
}
