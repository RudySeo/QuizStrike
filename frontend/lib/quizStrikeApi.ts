const playerCounts = { TWO_2: 2, FOUR_4: 4, EIGHT_8: 8 } as const;
const quizCounts = { NINE_9: 9, TWENTY_FIVE_25: 25, FORTY_NINE_49: 49, EIGHTY_ONE_81: 81 } as const;

export const playerOptions = Object.values(playerCounts);
export const quizOptions = Object.values(quizCounts);

export type MatchFilters = {
  maxPlayers: (typeof playerOptions)[number];
  quizCount: (typeof quizOptions)[number];
};

export type Player = { id: number; nickname: string };
type MatchStatus = "WAITING" | "RUNNING" | "FINISHED";

export type MatchSummary = MatchFilters & {
  id: number;
  hostPlayerId: number;
  participantCount: number;
  status: MatchStatus;
};

export type MatchState = MatchFilters & {
  id: number;
  hostPlayerId: number;
  participants: { playerId: number; nickname: string }[];
  status: MatchStatus;
};

type MatchResponse<T extends MatchFilters> = Omit<T, keyof MatchFilters> & {
  maxPlayers: keyof typeof playerCounts;
  quizCount: keyof typeof quizCounts;
};

export class ApiError extends Error {
  constructor(readonly status: number, readonly detail?: string) {
    super(detail ?? `Request failed (${status})`);
  }
}

const messages = new Map([
  ["Invalid nickname or password.", "닉네임 또는 비밀번호가 맞지 않아요."],
  ["Player already participates in a waiting or running match.", "이미 다른 게임방에 참여 중이에요."],
  ["Match is full.", "게임방 정원이 찼어요."],
  ["Only a waiting match can be joined.", "대기 중인 게임방에만 입장할 수 있어요."],
  ["Only a waiting match can be left.", "대기 중인 게임방에서만 퇴장할 수 있어요."],
  ["Player does not participate in this match.", "현재 이 게임방에 참가하고 있지 않아요."],
]);

export function apiErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    const message = error.detail && messages.get(error.detail);
    if (message) return message;
    if (error.status === 401) return "로그인이 필요해요.";
    if (error.status === 403) return "이 요청을 처리할 권한이 없어요.";
    if (error.status === 404) return "게임방을 찾을 수 없어요.";
    if (error.status === 400) return "입력 내용을 확인해 주세요.";
  }
  return fallback;
}

async function request(path: string, options?: RequestInit): Promise<Response> {
  const response = await fetch(path, { cache: "no-store", ...options });
  if (!response.ok) {
    let detail: string | undefined;
    if (response.headers.get("Content-Type")?.includes("json")) {
      const problem = await response.json().catch(() => null);
      if (typeof problem?.detail === "string") detail = problem.detail;
    }
    throw new ApiError(response.status, detail);
  }
  return response;
}

async function get<T>(path: string, signal?: AbortSignal): Promise<T> {
  return (await request(path, { signal })).json();
}

async function post(path: string, body?: object): Promise<Response> {
  const { headerName, token } = await get<{ headerName: string; token: string }>("/api/csrf");
  const headers = new Headers({ [headerName]: token });
  if (body) headers.set("Content-Type", "application/json");
  return request(path, { method: "POST", headers, body: body && JSON.stringify(body) });
}

function encodeFilters(filters: MatchFilters) {
  const maxPlayers = Object.entries(playerCounts).find(([, count]) => count === filters.maxPlayers)?.[0];
  const quizCount = Object.entries(quizCounts).find(([, count]) => count === filters.quizCount)?.[0];
  if (!maxPlayers || !quizCount) throw new Error("Unsupported match filters");
  return { maxPlayers, quizCount };
}

function decodeMatch<T extends MatchFilters>(match: MatchResponse<T>) {
  return { ...match, maxPlayers: playerCounts[match.maxPlayers], quizCount: quizCounts[match.quizCount] };
}

export async function logIn(nickname: string, password: string): Promise<Player> {
  return (await post("/api/players/login", { nickname, password })).json();
}

export function getCurrentPlayer(signal: AbortSignal): Promise<Player> {
  return get("/api/players/me", signal);
}

export async function getMatches(filters: MatchFilters, signal: AbortSignal): Promise<MatchSummary[]> {
  const query = new URLSearchParams(encodeFilters(filters));
  const matches = await get<MatchResponse<MatchSummary>[]>(`/api/matches?${query}`, signal);
  return matches.map((match) => decodeMatch<MatchSummary>(match));
}

export async function createMatch(filters: MatchFilters): Promise<MatchSummary> {
  const response = await post("/api/matches", encodeFilters(filters));
  return decodeMatch<MatchSummary>(await response.json());
}

export async function joinMatch(matchId: number): Promise<void> {
  await post(`/api/matches/${matchId}/join`);
}

export async function leaveMatch(matchId: string): Promise<void> {
  await post(`/api/matches/${matchId}/leave`);
}

export async function getMatchState(matchId: string, signal: AbortSignal): Promise<MatchState> {
  const match = await get<MatchResponse<MatchState>>(`/api/matches/${matchId}/state`, signal);
  return decodeMatch<MatchState>(match);
}
