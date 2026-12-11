import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { paths } from "../../../shared/routing/paths";
import { MarketAirport } from "../api/worldApi";
import { PollOptions } from "../model/pollRoute";
import { useAirportBrowser } from "../model/useAirportBrowser";
import { useHubs } from "../model/useHubs";
import { useQuotes } from "../model/useQuotes";
import { AirportBrowser } from "./AirportBrowser";
import { BuyHubPanel } from "./BuyHubPanel";
import { HubList } from "./HubList";

interface Props {
  /** Polling tuning; tests shorten it. */
  pollOptions?: Pick<PollOptions, "intervalMs" | "timeoutMs">;
}

/**
 * The player's hubs and buying one. Without a hub the airport browser opens at once for the free
 * first hub; otherwise "Buy another hub" opens it. Prices are the server's hub quotes.
 */
export function HubsPage({ pollOptions }: Props) {
  const hubs = useHubs(pollOptions);
  const browser = useAirportBrowser();
  const [browsing, setBrowsing] = useState(false);
  const [chosen, setChosen] = useState<MarketAirport | null>(null);
  const [sending, setSending] = useState(false);
  const [buyError, setBuyError] = useState<ApiError | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const list = hubs.list.status === "ready" ? hubs.list.data : null;
  // A cancelled purchase frees the airport again.
  const owned = useMemo(() => new Set((list ?? []).filter((h) => h.status !== "CANCELLED").map((h) => h.iata)), [list]);
  const noHub = list !== null && owned.size === 0;
  const showBrowser = noHub || browsing;
  const airports = showBrowser && browser.airports.status === "ready" && browser.step.level === "airports" ? browser.airports.data : null;
  const { quotes, invalidate } = useQuotes("hub", null, airports, owned);

  useEffect(() => {
    document.getElementById("hubs-title")?.focus();
  }, []);

  const firstActive = hubs.opened.length > 0 && list?.filter((h) => h.status === "ACTIVE").length === 1;

  async function confirm() {
    if (!chosen) return;
    setSending(true);
    setBuyError(null);
    const result = await hubs.buy(chosen);
    setSending(false);
    if (!result.ok) {
      setBuyError(result.error);
      return;
    }
    setNotice(
      result.accepted.status === "ACTIVE"
        ? `${chosen.iata} is now your hub.`
        : `${chosen.iata} is requested as a hub. It becomes active once the payment is confirmed.`
    );
    setChosen(null);
    setBrowsing(false);
    invalidate(); // the next hub costs more
  }

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="hubs-title" className="network__title" tabIndex={-1}>
        Hubs
      </h1>

      {notice && (
        <div className="new-route__accepted fleet__notice" role="status">
          <p>{notice}</p>
          {firstActive && (
            <p>
              <Link to={paths.newRoute}>Open your first route</Link>
            </p>
          )}
        </div>
      )}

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

      {list && list.length > 0 && (
        <section className="network__card" aria-labelledby="hub-list-title">
          <div className="section-head">
            <h2 id="hub-list-title" className="network__section-title">
              Your hubs ({list.length})
            </h2>
            <Link to={paths.network} className="section-head__link">
              Your routes
            </Link>
          </div>
          <HubList hubs={list} slow={hubs.slow} onRecheck={hubs.recheck} />
          {!showBrowser && (
            <div className="route-card__actions section-actions">
              <button
                type="button"
                className="button button--primary"
                onClick={() => {
                  setBrowsing(true);
                  setNotice(null);
                }}
              >
                Buy another hub
              </button>
            </div>
          )}
        </section>
      )}

      {showBrowser && (
        <section className="network__card" aria-labelledby="hub-browser-title">
          <div className="section-head">
            <h2 id="hub-browser-title" className="network__section-title">
              {noHub ? "Choose your first hub (free)" : "Buy another hub"}
            </h2>
            {!noHub && (
              <button
                type="button"
                className="button button--secondary button--small"
                onClick={() => {
                  setBrowsing(false);
                  setChosen(null);
                }}
              >
                Close
              </button>
            )}
          </div>
          <p className="detail-section__hint">
            {noHub
              ? "Your hub is where your routes start. Busier airports bring more passengers; the hub's runway decides which aircraft it accepts."
              : "Every hub you add costs more than the last, but routes from a new hub start with the full subsidy again."}
          </p>
          <AirportBrowser
            mode="hub"
            model={browser}
            quotes={quotes}
            ownedHubIatas={owned}
            selectedIata={chosen?.iata ?? null}
            onChoose={(a) => {
              setChosen(a);
              setBuyError(null);
            }}
          />
        </section>
      )}

      {showBrowser && chosen && (
        <BuyHubPanel
          key={chosen.iata}
          airport={chosen}
          quote={quotes[chosen.iata]}
          first={noHub}
          sending={sending}
          error={buyError}
          onConfirm={confirm}
          onCancel={() => setChosen(null)}
        />
      )}
    </main>
  );
}
