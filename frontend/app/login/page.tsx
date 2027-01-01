import type { Metadata } from "next";
import { AccountPage } from "../../components/AccountPage";

export const metadata: Metadata = { title: "로그인" };

export default async function LoginPage({
  searchParams,
}: {
  searchParams: Promise<{ resumeMatch?: string | string[] }>;
}) {
  const { resumeMatch } = await searchParams;
  const resumeMatchId = typeof resumeMatch === "string" && /^[1-9][0-9]{0,18}$/.test(resumeMatch)
    ? resumeMatch
    : undefined;
  return <AccountPage mode="login" resumeMatchId={resumeMatchId} />;
}
