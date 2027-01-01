import type { Metadata } from "next";
import { AccountPage } from "../../components/AccountPage";

export const metadata: Metadata = { title: "로그인" };

export default function LoginPage() {
  return <AccountPage mode="login" />;
}
