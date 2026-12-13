import { useId } from "react";
import { RankingEntry, RankingPage, Tier, TIERS } from "../api/progressionApi";
import { ownRow, pageNav } from "../model/ranking";
import { starsLabel, TIER_LABELS } from "../model/stars";
import { averageText } from "../model/strip";

interface Props {
  ranking: RankingPage;
  tier: Tier | null;
  onTier: (tier: Tier | null) => void;
  onPage: (page: number) => void;
  /** A page is loading (the previous one stays shown). */
  fetching?: boolean;
}

const ALL = "ALL";

/** Tier filter, one page of 50, own row highlighted or pinned under the page. Props only. */
export function RankingTable({ ranking, tier, onTier, onPage, fetching = false }: Props) {
  const filterId = useId();
  const nav = pageNav(ranking);
  const own = ownRow(ranking.entries, ranking.me);
  const mine = own.kind === "on-page" ? own.playerId : null;

  return (
    <div className="ranking" aria-busy={fetching}>
      <div className="ranking__controls">
        <label htmlFor={filterId} className="ranking__filter-label">
          Tier
        </label>
        <select
          id={filterId}
          className="select"
          value={tier ?? ALL}
          onChange={(e) => onTier(e.target.value === ALL ? null : (e.target.value as Tier))}
        >
          <option value={ALL}>All tiers</option>
          {TIERS.map((t) => (
            <option key={t} value={t}>
              {TIER_LABELS[t]}
            </option>
          ))}
        </select>
        {ranking.gameDay && <span className="ranking__day">Game day {ranking.gameDay}</span>}
      </div>

      {ranking.gameDay === null ? (
        <p className="network__empty">The first ranking is drawn up after the first game midnight with results.</p>
      ) : (
        <table className="results-table ranking__table">
          <caption className="visually-hidden">
            Ranking by 7-day average structural profit{tier ? `, ${TIER_LABELS[tier]} tier` : ""}, page {nav.current} of {nav.total}
          </caption>
          <thead>
            <tr>
              <th scope="col">#</th>
              <th scope="col">Airline</th>
              <th scope="col">7-day average</th>
              <th scope="col">Stars</th>
            </tr>
          </thead>
          <tbody>
            {ranking.entries.length === 0 && (
              <tr>
                <td colSpan={4} className="network__empty">
                  No player in this tier.
                </td>
              </tr>
            )}
            {ranking.entries.map((entry) => (
              <Row key={entry.playerId} entry={entry} own={entry.playerId === mine} />
            ))}
          </tbody>
          {own.kind === "pinned" && (
            <tbody className="ranking__pinned" data-testid="ranking-pinned">
              <tr aria-hidden="true" className="ranking__gap">
                <td colSpan={4}>…</td>
              </tr>
              <Row entry={own.entry} own />
            </tbody>
          )}
        </table>
      )}

      {nav.total > 1 && (
        <nav className="ranking__pages" aria-label="Ranking pages">
          <button type="button" className="button button--secondary button--small" disabled={!nav.hasPrevious || fetching} onClick={() => onPage(ranking.page - 1)}>
            Previous page
          </button>
          <span aria-live="polite">
            Page {nav.current} of {nav.total}
          </span>
          <button type="button" className="button button--secondary button--small" disabled={!nav.hasNext || fetching} onClick={() => onPage(ranking.page + 1)}>
            Next page
          </button>
        </nav>
      )}
    </div>
  );
}

function Row({ entry, own }: { entry: RankingEntry; own: boolean }) {
  return (
    <tr className={own ? "ranking__row ranking__row--own" : "ranking__row"} data-testid={`rank-${entry.playerId}`} data-own={own}>
      <td>{entry.position}</td>
      <th scope="row">
        {entry.displayName}
        {own && <span className="ranking__you"> (you)</span>}
      </th>
      <td className={`profit profit--${entry.sevenDayAverage > 0 ? "gain" : entry.sevenDayAverage < 0 ? "loss" : "even"}`}>{averageText(entry.sevenDayAverage)}</td>
      <td>
        <span aria-hidden="true">{entry.stars > 0 ? `★ ${entry.stars}` : "—"}</span>
        <span className="visually-hidden">
          {starsLabel(entry.stars)}, {TIER_LABELS[entry.tier]}
        </span>
      </td>
    </tr>
  );
}
