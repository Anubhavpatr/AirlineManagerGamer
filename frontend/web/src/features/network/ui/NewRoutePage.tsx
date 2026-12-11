import { useEffect, useId, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { MarketAirport } from "../api/worldApi";
import { PollOptions } from "../model/pollRoute";
import { useAirportBrowser } from "../model/useAirportBrowser";
import { useAudit } from "../model/useAudit";
import { activeHubs, useHubs } from "../model/useHubs";
import { useQuotes } from "../model/useQuotes";
import { servedFrom, useRouteList } from "../model/useRouteList";
import { useRouteOpening } from "../model/useRouteOpening";
import { AirportBrowser } from "./AirportBrowser";
import { NeedHubNotice } from "./NeedHubNotice";
import { RouteDetailPanel } from "./RouteDetailPanel";

interface Props {
  /** Polling tuning; tests shorten it. */
  pollOptions?: Pick<PollOptions, "intervalMs" | "timeoutMs">;
}

/**
 * The route flow: pick the hub (when there is more than one), browse to a destination, audit it
 * if wanted, and open the route at the server's quote. The page owns every hook; the browser and
 * panels only get props.
 */
export function NewRoutePage({ pollOptions }: Props) {
  const hubs = useHubs(pollOptions);
  const routeList = useRouteList();
  const browser = useAirportBrowser();
  const hubSelectId = useId();
  const active = activeHubs(hubs.list);
  const [hubIata, setHubIata] = useState<string | null>(null);
  const origin = active.find((h) => h.iata === hubIata) ?? active[0] ?? null;
  const originIata = origin?.iata ?? null;
  const [destination, setDestination] = useState<MarketAirport | null>(null);

  const served = useMemo(() => servedFrom(routeList.routes, originIata), [routeList.routes, originIata]);
  const skip = useMemo(() => new Set([...(originIata ? [originIata] : []), ...served]), [originIata, served]);
  const airports = browser.airports.status === "ready" && browser.step.level === "airports" ? browser.airports.data : null;
  const { quotes, invalidate } = useQuotes("route", originIata, airports, skip);
  const audit = useAudit(originIata, destination?.iata ?? null, pollOptions);
  const opening = useRouteOpening(pollOptions);
  const { reset: resetOpening } = opening;

  useEffect(() => {
    document.getElementById("new-route-title")?.focus();
  }, []);

  // Another hub or destination: the previous opening no longer applies.
  useEffect(() => {
    resetOpening();
  }, [originIata, destination?.iata, resetOpening]);

  // Once a route is open the hub's discount has moved and the pair is taken.
  const openedRouteId = opening.state.status === "settled" && opening.state.route.status === "ACTIVE" ? opening.state.route.routeId : null;
  const { reload: reloadRoutes } = routeList;
  useEffect(() => {
    if (!openedRouteId) return;
    invalidate();
    reloadRoutes();
  }, [openedRouteId, invalidate, reloadRoutes]);

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.network} className="network__back">
          <span aria-hidden="true">←</span> Back to your routes
        </Link>
      </nav>
      <h1 id="new-route-title" className="network__title" tabIndex={-1}>
        Open a new route
      </h1>

      {hubs.list.status === "loading" && (
        <p className="network__status" role="status">
          Loading your hubs…
        </p>
      )}
      {hubs.list.status === "error" && (
        <div className="network__card network__status">
          <p role="alert">{hubs.list.message}</p>
          <button type="button" className="button button--secondary" onClick={hubs.reload}>
            Try again
          </button>
        </div>
      )}
      {hubs.list.status === "ready" && !origin && (
        <section className="network__card">
          <NeedHubNotice />
        </section>
      )}

      {origin && (
        <>
          <section className="network__card" aria-labelledby="origin-title">
            <h2 id="origin-title" className="network__section-title">
              Start from
            </h2>
            {active.length > 1 ? (
              <div className="field">
                <label htmlFor={hubSelectId}>Hub</label>
                <select
                  id={hubSelectId}
                  className="select"
                  value={origin.iata}
                  onChange={(e) => {
                    setHubIata(e.target.value);
                    setDestination(null);
                  }}
                >
                  {active.map((h) => (
                    <option key={h.hubId} value={h.iata}>
                      {h.iata} · {h.name}, {h.city}
                    </option>
                  ))}
                </select>
              </div>
            ) : (
              <p className="new-route__origin">
                From your hub <strong>{origin.iata}</strong> · {origin.name}, {origin.city}
              </p>
            )}
          </section>

          <section className="network__card" aria-labelledby="destination-title">
            <h2 id="destination-title" className="network__section-title">
              Choose a destination
            </h2>
            <AirportBrowser
              mode="route"
              model={browser}
              quotes={quotes}
              originIata={origin.iata}
              servedIatas={served}
              selectedIata={destination?.iata ?? null}
              onChoose={setDestination}
            />
          </section>

          {destination && (
            <RouteDetailPanel
              key={`${origin.iata}-${destination.iata}`}
              originIata={origin.iata}
              airport={destination}
              quote={quotes[destination.iata]}
              audit={audit}
              onRequestAudit={audit.request}
              onRecheckAudit={audit.recheck}
              opening={opening.state}
              onOpen={() => opening.open(origin.iata, destination.iata)}
              onRecheckOpening={opening.recheck}
              onAnother={() => setDestination(null)}
            />
          )}
        </>
      )}
    </main>
  );
}
