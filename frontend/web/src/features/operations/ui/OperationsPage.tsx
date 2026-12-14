import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { PollTuning } from "../../../shared/query/usePollUntilSettled";
import { Fares } from "../api/operationsApi";
import { errorMessage } from "../model/messages";
import { cooldownFrom } from "../model/characteristics";
import { useCharacteristics, useSetSpending } from "../model/useCharacteristics";
import { useGameClock, useResults, useRouteMarkets, useSetFares } from "../model/useOperations";
import { useStudies } from "../model/useStudies";
import { CharacteristicsPanel } from "./CharacteristicsPanel";
import { ResultsTable } from "./ResultsTable";
import { RouteMarketCard } from "./RouteMarketCard";

interface Props {
  /** Polling tuning for studies; tests shorten it. */
  pollOptions?: PollTuning;
}

/** Days shown in the results table. */
export const RESULT_DAYS = 7;

/**
 * Operations: per open route its demand against offer, fares and paid studies, then the last
 * seven game days of results. The page owns the hooks; the widgets only get props.
 */
export function OperationsPage({ pollOptions }: Props) {
  const markets = useRouteMarkets();
  const results = useResults(RESULT_DAYS);
  const gameClock = useGameClock();
  const fares = useSetFares();
  const studies = useStudies(pollOptions);
  const [fareErrors, setFareErrors] = useState<Record<string, string>>({});
  const { save } = fares;
  const characteristics = useCharacteristics();
  const spending = useSetSpending();
  const [spendingRejection, setSpendingRejection] = useState<{ message: string; until: string | null } | null>(null);
  const { save: saveLevel } = spending;

  const saveSpending = useCallback(
    async (level: number) => {
      setSpendingRejection(null);
      const error = await saveLevel(level);
      if (error) setSpendingRejection({ message: errorMessage(error), until: cooldownFrom(error) });
    },
    [saveLevel]
  );

  useEffect(() => {
    document.getElementById("operations-title")?.focus();
  }, []);

  const saveFares = useCallback(
    async (routeId: string, next: Fares) => {
      setFareErrors(({ [routeId]: _dropped, ...rest }) => rest);
      const error = await save(routeId, next);
      if (error) setFareErrors((e) => ({ ...e, [routeId]: errorMessage(error) }));
    },
    [save]
  );

  const routeNames = new Map(markets.status === "ready" ? markets.data.map((m) => [m.routeId, `${m.from} → ${m.to}`] as const) : []);

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="operations-title" className="network__title" tabIndex={-1}>
        Operations
      </h1>

      <section className="network__card" aria-labelledby="operations-routes-title">
        <h2 id="operations-routes-title" className="network__section-title">
          Routes, fares and demand
        </h2>
        <p className="operations__legend" aria-label="Chart legend">
          <span className="offer-level--over">■ Offer above demand</span>
          <span className="offer-level--healthy">■ Healthy (demand up to 10 % above offer)</span>
          <span className="offer-level--unmet">■ Demand unmet</span>
        </p>
        {markets.status === "loading" && (
          <p className="network__status" role="status">
            Loading your routes…
          </p>
        )}
        {markets.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(markets.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={markets.reload}>
              Try again
            </button>
          </div>
        )}
        {markets.status === "ready" && markets.data.length === 0 && (
          <p className="network__empty">
            No open route yet. <Link to={paths.network}>Open a route</Link> and assign an aircraft to start earning.
          </p>
        )}
        {markets.status === "ready" && markets.data.length > 0 && (
          <ul className="route-list">
            {markets.data.map((market) => (
              <RouteMarketCard
                key={market.routeId}
                market={market}
                gameClock={gameClock}
                saving={fares.saving.has(market.routeId)}
                fareError={fareErrors[market.routeId] ?? null}
                onSaveFares={(next) => void saveFares(market.routeId, next)}
                study={studies.of(market.routeId)}
                onSimulate={(f) => void studies.request({ routeId: market.routeId, kind: "SIMULATION", fares: f })}
                onAudit={() => void studies.request({ routeId: market.routeId, kind: "AUDIT", from: market.from, to: market.to })}
                onRecheckStudy={() => studies.recheck(market.routeId)}
              />
            ))}
          </ul>
        )}
      </section>

      <section className="network__card" aria-labelledby="operations-characteristics-title">
        <h2 id="operations-characteristics-title" className="network__section-title">
          Passenger characteristics and spending
        </h2>
        {characteristics.status === "loading" && (
          <p className="network__status" role="status">
            Loading the characteristics…
          </p>
        )}
        {characteristics.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(characteristics.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={characteristics.reload}>
              Try again
            </button>
          </div>
        )}
        {characteristics.status === "ready" && (
          <CharacteristicsPanel
            characteristics={characteristics.data}
            gameClock={gameClock}
            saving={spending.saving}
            spendingError={spendingRejection?.message ?? null}
            rejectedUntil={spendingRejection?.until ?? null}
            onSaveSpending={(level) => void saveSpending(level)}
          />
        )}
      </section>

      <section className="network__card" aria-labelledby="operations-results-title">
        <h2 id="operations-results-title" className="network__section-title">
          Last {RESULT_DAYS} game days
        </h2>
        {results.status === "loading" && (
          <p className="network__status" role="status">
            Loading results…
          </p>
        )}
        {results.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(results.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={results.reload}>
              Try again
            </button>
          </div>
        )}
        {results.status === "ready" && <ResultsTable results={results.data} routeNames={routeNames} />}
      </section>
    </main>
  );
}
