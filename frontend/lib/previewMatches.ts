export const playerOptions = [2, 4, 8] as const;
export const quizOptions = [9, 25, 49, 81] as const;

export type MaxPlayers = (typeof playerOptions)[number];
export type QuizCount = (typeof quizOptions)[number];

const players = {
  mina: { nickname: "미나", color: "indigo" },
  haru: { nickname: "하루", color: "mint" },
  joon: { nickname: "준", color: "orange" },
  sol: { nickname: "솔", color: "purple" },
} as const;

type PreviewPlayerId = keyof typeof players;

export type PreviewMatch = {
  id: string;
  maxPlayers: MaxPlayers;
  quizCount: QuizCount;
  hostId: PreviewPlayerId;
  participantIds: readonly PreviewPlayerId[];
  viewerId: PreviewPlayerId;
};

export const previewMatches: readonly PreviewMatch[] = [
  { id: "101", maxPlayers: 4, quizCount: 25, hostId: "mina", participantIds: ["mina", "haru", "joon"], viewerId: "mina" },
  { id: "102", maxPlayers: 4, quizCount: 25, hostId: "haru", participantIds: ["haru", "sol"], viewerId: "sol" },
  { id: "103", maxPlayers: 4, quizCount: 25, hostId: "joon", participantIds: ["joon", "sol", "mina", "haru"], viewerId: "sol" },
  { id: "104", maxPlayers: 2, quizCount: 9, hostId: "sol", participantIds: ["sol"], viewerId: "sol" },
  { id: "105", maxPlayers: 2, quizCount: 9, hostId: "mina", participantIds: ["mina", "joon"], viewerId: "mina" },
  { id: "106", maxPlayers: 8, quizCount: 49, hostId: "joon", participantIds: ["joon", "mina", "haru"], viewerId: "mina" },
];

export { players as previewPlayers };
