import { RankingEntry, RankingPage } from "../api/progressionApi";

/** Pages of the (filtered) ranking, at least one (decision 8). */
export function pageCount(players: number, pageSize: number): number {
  if (pageSize <= 0) return 1;
  return Math.max(1, Math.ceil(players / pageSize));
}

export interface PageNav {
  /** 1-based, for "Page 2 of 5". */
  current: number;
  total: number;
  hasPrevious: boolean;
  hasNext: boolean;
}

export function pageNav(page: Pick<RankingPage, "page" | "players" | "pageSize">): PageNav {
  const total = pageCount(page.players, page.pageSize);
  return { current: page.page + 1, total, hasPrevious: page.page > 0, hasNext: page.page + 1 < total };
}

/** Where the player's own row goes: highlighted on the page, pinned under it, or nowhere (decision 9). */
export type OwnRow = { kind: "on-page"; playerId: string } | { kind: "pinned"; entry: RankingEntry } | { kind: "none" };

export function ownRow(entries: ReadonlyArray<RankingEntry>, me: RankingEntry | null): OwnRow {
  if (me === null) return { kind: "none" };
  if (entries.some((e) => e.playerId === me.playerId)) return { kind: "on-page", playerId: me.playerId };
  return { kind: "pinned", entry: me };
}
