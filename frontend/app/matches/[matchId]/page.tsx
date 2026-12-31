import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { MatchRoom } from "./MatchRoom";

export const metadata: Metadata = { title: "게임방" };

export default async function MatchPage({ params }: { params: Promise<{ matchId: string }> }) {
  const { matchId } = await params;
  if (!/^[1-9][0-9]{0,18}$/.test(matchId) || BigInt(matchId) > BigInt("9223372036854775807")) notFound();
  return <MatchRoom key={matchId} matchId={matchId} />;
}
