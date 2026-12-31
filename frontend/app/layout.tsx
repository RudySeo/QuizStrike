import type { Metadata } from "next";
import type { ReactNode } from "react";
import { AppHeader } from "../components/AppHeader";
import { PlayerSession } from "../components/PlayerSession";
import "./globals.css";

export const metadata: Metadata = {
  title: { default: "QuizStrike", template: "%s | QuizStrike" },
  description: "같은 보드에서 주관식 퀴즈를 풀고 점수를 겨루는 퀴즈 쟁탈전",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="ko">
      <body>
        <PlayerSession>
          <AppHeader />
          {children}
        </PlayerSession>
      </body>
    </html>
  );
}
