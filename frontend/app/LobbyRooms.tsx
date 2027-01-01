"use client";

import { useRouter } from "next/navigation";
import { type ReactNode, useEffect, useRef, useState } from "react";
import button from "../components/Button.module.css";
import { CreateMatchDialog } from "../components/CreateMatchDialog";
import { usePlayerSession } from "../components/PlayerSession";
import { RoomCard } from "../components/RoomCard";
import { ApiError, apiErrorMessage, createMatch, getMatches, joinMatch, type MatchFilters, type MatchSummary } from "../lib/quizStrikeApi";
import styles from "./page.module.css";

type RoomsResult =
  | { key: string; matches: MatchSummary[] }
  | { key: string; error: string };

export function LobbyRooms({ maxPlayers, quizCount, showAll, children }: MatchFilters & { showAll: boolean; children: ReactNode }) {
  const router = useRouter();
  const { session, setPlayer } = usePlayerSession();
  const dialog = useRef<HTMLDialogElement>(null);
  const [result, setResult] = useState<RoomsResult | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [pending, setPending] = useState<number | "create" | null>(null);
  const [joinError, setJoinError] = useState<string | null>(null);
  const [createError, setCreateError] = useState<string | null>(null);
  const filterKey = showAll ? "all" : `${maxPlayers}/${quizCount}`;
  const current = result?.key === filterKey ? result : null;

  useEffect(() => {
    const controller = new AbortController();
    getMatches(showAll ? null : { maxPlayers, quizCount }, controller.signal).then(
      (matches) => {
        if (!controller.signal.aborted) setResult({ key: filterKey, matches });
      },
      (error: unknown) => {
        if (!controller.signal.aborted) {
          setResult({ key: filterKey, error: apiErrorMessage(error, "게임방 목록을 불러오지 못했어요.") });
        }
      },
    );
    return () => controller.abort();
  }, [maxPlayers, quizCount, showAll, filterKey, attempt]);

  function reload() {
    setResult(null);
    setAttempt((value) => value + 1);
  }

  function sendToLogin() {
    setPlayer(null);
    router.push("/login");
  }

  function openCreateDialog() {
    if (session.status !== "authenticated") {
      sendToLogin();
      return;
    }
    setCreateError(null);
    dialog.current?.showModal();
  }

  async function create(filters: MatchFilters) {
    if (pending !== null) return;
    setCreateError(null);
    setPending("create");
    try {
      const match = await createMatch(filters);
      dialog.current?.close();
      router.push(`/matches/${match.id}`);
    } catch (error) {
      setPending(null);
      if (error instanceof ApiError && error.status === 401) {
        dialog.current?.close();
        sendToLogin();
      } else {
        setCreateError(apiErrorMessage(error, "게임방을 만들지 못했어요."));
      }
    }
  }

  async function join(matchId: number) {
    if (pending !== null) return;
    if (session.status !== "authenticated") {
      sendToLogin();
      return;
    }
    setJoinError(null);
    setPending(matchId);
    try {
      await joinMatch(matchId);
      router.push(`/matches/${matchId}`);
    } catch (error) {
      setPending(null);
      if (error instanceof ApiError && error.status === 401) {
        sendToLogin();
      } else {
        setJoinError(apiErrorMessage(error, "게임방에 입장하지 못했어요."));
        if (error instanceof ApiError && (error.status === 404 || error.status === 409)) reload();
      }
    }
  }

  const actionsDisabled = pending !== null || session.status === "loading";
  return (
    <section className={styles.rooms} aria-labelledby="room-list-title">
      <div className={styles.roomHeading}>
        <div className={styles.roomTitle}>
          <h2 id="room-list-title">대기 중인 게임방</h2>
          {current && "matches" in current && <span aria-live="polite">{current.matches.length}개</span>}
        </div>
        <button type="button" className={`${button.button} ${button.primary}`} onClick={openCreateDialog} disabled={actionsDisabled}>
          게임방 만들기
        </button>
      </div>
      {children}
      {joinError && <p role="alert" className={`error-message ${styles.actionError}`}>{joinError}</p>}
      {!current ? (
        <p className={styles.empty} role="status">게임방을 불러오는 중이에요.</p>
      ) : "error" in current ? (
        <div className={styles.empty}>
          <p role="alert" className="error-message">{current.error}</p>
          <button type="button" className={`${button.button} ${button.secondary}`} onClick={reload}>다시 조회</button>
        </div>
      ) : current.matches.length ? (
        <div className={styles.roomGrid}>
          {current.matches.map((match) => (
            <RoomCard
              key={match.id}
              match={match}
              canReenter={session.status === "authenticated"}
              disabled={actionsDisabled}
              joining={pending === match.id}
              onJoin={join}
            />
          ))}
        </div>
      ) : (
        <p className={styles.empty}>{showAll ? "대기 중인 게임방이 없어요." : "선택한 조건에 맞는 게임방이 없어요."}</p>
      )}
      <CreateMatchDialog
        key={filterKey}
        dialog={dialog}
        filters={{ maxPlayers, quizCount }}
        submitting={pending === "create"}
        error={createError}
        onCreate={create}
      />
    </section>
  );
}
