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
export type Difficulty = "EASY" | "MEDIUM" | "HARD" | "HARDEST";
export type QuizResultType = "SOLVING" | "BEST" | "GOOD" | "WRONG_LIMIT" | "TIMEOUT" | "GIVE_UP";

export const difficultyLabels: Record<Difficulty, string> = {
  HARDEST: "최상", HARD: "상", MEDIUM: "중", EASY: "하",
};

export type PlayerStatistics = {
  totalMatches: number;
  difficulties: {
    difficulty: Difficulty;
    completedCount: number;
    successRate: number | null;
    failureRate: number | null;
  }[];
};

export type BoardCell = {
  matchQuizId: number;
  boardPosition: number;
  difficulty: Difficulty;
  status: "OPEN" | "SOLVED" | "UNSOLVED";
  solvingCount: number;
  myResultType: QuizResultType | null;
};

export type ActiveQuiz = {
  quizResultId: number;
  matchQuizId: number;
  question: string;
  difficulty: Difficulty;
  expiresAt: string;
  wrongCount: number;
  nextAttemptNo: number;
};

export type AnswerAttempt = { attemptNo: number; answer: string };

type QuizAnswer = {
  resultType: QuizResultType;
  wrongCount: number;
  earnedScore: number;
};

export type MatchSummary = MatchFilters & {
  id: number;
  hostPlayerId: number;
  participantCount: number;
  status: MatchStatus;
};

export type MatchState = MatchFilters & {
  id: number;
  hostPlayerId: number;
  participants: { playerId: number; nickname: string; score: number }[];
  status: MatchStatus;
  endsAt: string | null;
  remainingMillis: number;
  board: BoardCell[];
  activeQuiz: ActiveQuiz | null;
  rankings: { rank: number; playerId: number; nickname: string; score: number }[] | null;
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
  ["Nickname must contain between 1 and 50 characters.", "닉네임은 1~50자로 입력해 주세요."],
  ["Nickname is already registered.", "이미 사용 중인 닉네임이에요."],
  ["Player already participates in a waiting or running match.", "이미 다른 게임방에 참여 중이에요."],
  ["Match is full.", "게임방 정원이 찼어요."],
  ["Only a waiting match can be joined.", "대기 중인 게임방에만 입장할 수 있어요."],
  ["Only a waiting match can be left.", "대기 중인 게임방에서만 퇴장할 수 있어요."],
  ["Player does not participate in this match.", "현재 이 게임방에 참가하고 있지 않아요."],
  ["Only the host can start the match.", "방장만 게임을 시작할 수 있어요."],
  ["Match must be full before starting.", "정원이 찬 뒤 게임을 시작할 수 있어요."],
  ["Only a waiting match can be started.", "이미 시작했거나 종료된 게임이에요."],
  ["The match is not accepting gameplay requests at this time.", "게임의 제출 시간이 끝났어요."],
  ["This quiz has already been attempted.", "이미 풀이를 시도한 문제예요."],
  ["This quiz is no longer available for selection.", "현재 보드에서 선택할 수 없는 문제예요."],
  ["Player is already solving a quiz.", "이미 풀이 중인 문제가 있어요."],
  ["This is not the next available answer attempt.", "이미 다른 시도가 처리됐어요. 현재 풀이를 다시 확인해 주세요."],
  ["This quiz is no longer available for answering.", "이 문제의 답변 제출이 마감됐어요."],
  ["This quiz is no longer available to give up.", "이미 풀이가 끝났어요."],
]);

export function apiErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    const message = error.detail && messages.get(error.detail);
    if (message) return message;
    if (error.status === 409 && error.detail?.startsWith("Not enough ") && error.detail.includes(" quizzes:")) {
      return "선택한 문제 수를 출제하기에 퀴즈가 부족해요.";
    }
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

export async function logOut(): Promise<void> {
  await post("/api/players/logout");
}

export async function signUp(nickname: string, password: string): Promise<Player> {
  return (await post("/api/players", { nickname, password })).json();
}

export function getCurrentPlayer(signal: AbortSignal): Promise<Player> {
  return get("/api/players/me", signal);
}

export function getPlayerStatistics(signal: AbortSignal): Promise<PlayerStatistics> {
  return get("/api/players/me/statistics", signal);
}

export async function getMatches(filters: MatchFilters | null, signal: AbortSignal): Promise<MatchSummary[]> {
  const path = filters ? `/api/matches?${new URLSearchParams(encodeFilters(filters))}` : "/api/matches/waiting";
  const matches = await get<MatchResponse<MatchSummary>[]>(path, signal);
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

export async function startMatch(matchId: string): Promise<void> {
  await post(`/api/matches/${matchId}/start`);
}

export async function selectQuiz(matchId: string, matchQuizId: number): Promise<void> {
  await post(`/api/matches/${matchId}/quizzes/${matchQuizId}/select`);
}

export async function submitAnswer(matchId: string, quizResultId: number, attempt: AnswerAttempt): Promise<QuizAnswer> {
  return (await post(`/api/matches/${matchId}/quiz-results/${quizResultId}/answers`, attempt)).json();
}

export async function giveUpQuiz(matchId: string, quizResultId: number): Promise<{ resultType: "GIVE_UP" | "TIMEOUT" }> {
  return (await post(`/api/matches/${matchId}/quiz-results/${quizResultId}/give-up`)).json();
}

export async function getMatchState(matchId: string, signal: AbortSignal): Promise<MatchState> {
  const match = await get<MatchResponse<MatchState>>(`/api/matches/${matchId}/state`, signal);
  return decodeMatch<MatchState>(match);
}
