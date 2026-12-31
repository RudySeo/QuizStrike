import type { Metadata } from "next";
import { LoginForm } from "../../components/LoginForm";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "로그인" };

export default function LoginPage() {
  return (
    <main className={`page ${styles.main}`}>
      <section className={styles.card} aria-labelledby="login-title">
        <h1 id="login-title">로그인</h1>
        <p className={styles.intro} id="login-preview">미리보기에서는 예시 닉네임과 비밀번호를 입력해 게임방 목록으로 이동할 수 있어요.</p>
        <LoginForm />
      </section>
    </main>
  );
}
