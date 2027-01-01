import type { Metadata } from "next";
import { StatisticsView } from "./StatisticsView";

export const metadata: Metadata = { title: "내 전적" };

export default function StatisticsPage() {
  return <StatisticsView />;
}
