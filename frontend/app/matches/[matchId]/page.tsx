import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { WaitingRoom } from "./WaitingRoom";

export const metadata: Metadata = { title: "대기실" };

export default async function WaitingRoomPage({ params }: { params: Promise<{ matchId: string }> }) {
  const { matchId } = await params;
  if (!/^[1-9][0-9]{0,18}$/.test(matchId) || BigInt(matchId) > BigInt("9223372036854775807")) notFound();
  return <WaitingRoom key={matchId} matchId={matchId} />;
}
