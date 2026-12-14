import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { signedAmount } from "../../operations/model/profit";
import { Allocation, Standing, Tier } from "../api/progressionApi";
import { errorMessage } from "../model/messages";
import { nextThresholdText } from "../model/stars";
import { averageText, StripPoint } from "../model/strip";
import { Loadable, useAllocatePoints, useCharacteristicPoints, useRanking, useStanding } from "../model/useProgression";
import { PointsPanel } from "./PointsPanel";
import { ProfitStrip } from "./ProfitStrip";
import { RankingTable } from "./RankingTable";
import { StarsBadge } from "./StarsBadge";

/** A day not recorded is drawn as missing (decision 7). */
export function standingStrip(standing: Standing): StripPoint[] {
  return standing.days.map((d) => ({ gameDay: d.gameDay, bar: d.recorded ? d.structuralProfit : null }));
}

/**
 * `/standing`: stars and the seven days behind the average, the ranking, and the research points.
 * The page owns the hooks; the widgets only get props.
 */
export function StandingPage() {
  const standing = useStanding();
  const [tier, setTier] = useState<Tier | null>(null);
  const [page, setPage] = useState(0);
  const ranking = useRanking(tier, page);
  const points = useCharacteristicPoints();
  const allocation = useAllocatePoints();
  const [allocationError, setAllocationError] = useState<string | null>(null);

  useEffect(() => {
    document.getElementById("standing-title")?.focus();
  }, []);

  async function allocate(a: Allocation): Promise<boolean> {
    setAllocationError(null);
    const error = await allocation.allocate(a);
    if (error) setAllocationError(errorMessage(error));
    return error === null;
  }

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="standing-title" className="network__title" tabIndex={-1}>
        Standing
      </h1>

      <section className="network__card" aria-labelledby="standing-stars-title">
        <h2 id="standing-stars-title" className="network__section-title">
          Stars
        </h2>
        <LoadState state={standing} what="your standing">
          {(s) => <StandingSummary standing={s} />}
        </LoadState>
      </section>

      <section className="network__card" aria-labelledby="standing-ranking-title">
        <h2 id="standing-ranking-title" className="network__section-title">
          Ranking
        </h2>
        <LoadState state={ranking} what="the ranking">
          {(r) => (
            <RankingTable
              ranking={r}
              tier={tier}
              fetching={ranking.fetching}
              onTier={(t) => {
                setTier(t);
                setPage(0);
              }}
              onPage={setPage}
            />
          )}
        </LoadState>
      </section>

      <section className="network__card" aria-labelledby="standing-points-title">
        <h2 id="standing-points-title" className="network__section-title">
          Research points
        </h2>
        <p className="network__empty">
          Completed bonus research adds points. Each point raises a passenger characteristic by one (see <Link to={paths.operations}>Operations</Link>).
        </p>
        <LoadState state={points} what="your research points">
          {(p) => <PointsPanel points={p} allocating={allocation.allocating} error={allocationError} onAllocate={allocate} />}
        </LoadState>
      </section>
    </main>
  );
}

function StandingSummary({ standing }: { standing: Standing }) {
  return (
    <div className="standing">
      <div className="standing__head">
        <StarsBadge stars={standing.stars} tier={standing.tier} />
        <p className="standing__average">
          7-day average: <strong className={`profit profit--${standing.sevenDayAverage > 0 ? "gain" : standing.sevenDayAverage < 0 ? "loss" : "even"}`}>{averageText(standing.sevenDayAverage)}</strong>
        </p>
      </div>
      <p className="standing__next" data-testid="next-threshold">
        {nextThresholdText(standing.next, standing.sevenDayAverage)}
      </p>
      {standing.gameDay === null || standing.days.length === 0 ? (
        <p className="network__empty">No game day result yet. Stars follow the 7-day average of the structural profit.</p>
      ) : (
        <>
          <ProfitStrip points={standingStrip(standing)} testId="standing-strip" />
          <table className="results-table standing__days">
            <caption className="visually-hidden">The seven game days behind the average, oldest first</caption>
            <thead>
              <tr>
                <th scope="col">Game day</th>
                <th scope="col">Structural profit</th>
              </tr>
            </thead>
            <tbody>
              {standing.days.map((d) => (
                <tr key={d.gameDay} data-testid={`standing-day-${d.gameDay}`}>
                  <th scope="row">{d.gameDay}</th>
                  <td className={d.recorded ? `profit profit--${d.structuralProfit > 0 ? "gain" : d.structuralProfit < 0 ? "loss" : "even"}` : "network__empty"}>
                    {d.recorded ? signedAmount(d.structuralProfit) : "No result (counts 0)"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="field__hint">The average is the sum of these seven days divided by 7; a day without a result counts 0.</p>
        </>
      )}
    </div>
  );
}

function LoadState<T>({ state, what, children }: { state: Loadable<T>; what: string; children: (data: T) => JSX.Element }) {
  if (state.status === "loading")
    return (
      <p className="network__status" role="status">
        Loading {what}…
      </p>
    );
  if (state.status === "error")
    return (
      <div className="network__status">
        <p className="network__error" role="alert">
          {errorMessage(state.error)}
        </p>
        <button type="button" className="button button--secondary button--small" onClick={state.reload}>
          Try again
        </button>
      </div>
    );
  return children(state.data);
}
