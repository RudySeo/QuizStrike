import type { Metadata } from "next";
import { LoginForm } from "../../components/LoginForm";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "로그인" };

export default function LoginPage() {
  return (
    <main className={`page ${styles.main}`}>
      <section className={styles.card} aria-labelledby="login-title">
        <h1 id="login-title">로그인</h1>
        <p className={styles.intro}>가입한 닉네임과 비밀번호를 입력해 주세요.</p>
        <LoginForm />
      </section>
    </main>
  );
}
