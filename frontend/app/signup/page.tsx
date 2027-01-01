import type { Metadata } from "next";
import { AccountPage } from "../../components/AccountPage";

export const metadata: Metadata = { title: "회원가입" };

export default function SignupPage() {
  return <AccountPage mode="signup" />;
}
