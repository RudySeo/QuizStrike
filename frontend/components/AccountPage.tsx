import Link from "next/link";
import { AccountForm } from "./AccountForm";
import styles from "./AccountPage.module.css";

const content = {
  login: {
    title: "로그인",
    intro: "가입한 닉네임과 비밀번호를 입력해 주세요.",
    prompt: "아직 계정이 없나요?",
    otherPage: "/signup",
    otherLabel: "회원가입",
  },
  signup: {
    title: "회원가입",
    intro: "닉네임과 비밀번호를 만들면 바로 게임에 참여할 수 있어요.",
    prompt: "이미 계정이 있나요?",
    otherPage: "/login",
    otherLabel: "로그인",
  },
} as const;

export function AccountPage({ mode, resumeMatchId }: { mode: keyof typeof content; resumeMatchId?: string }) {
  const page = content[mode];
  return (
    <main className={`page ${styles.main}`}>
      <section className={styles.card} aria-labelledby="account-title">
        <h1 id="account-title">{page.title}</h1>
        <p className={styles.intro}>{page.intro}</p>
        <AccountForm mode={mode} resumeMatchId={resumeMatchId} />
        <p className={styles.switchPage}>{page.prompt} <Link href={page.otherPage}>{page.otherLabel}</Link></p>
      </section>
    </main>
  );
}
