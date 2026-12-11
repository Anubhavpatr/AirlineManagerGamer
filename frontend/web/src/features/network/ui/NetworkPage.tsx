import { MouseEvent, useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { errorMessage } from "../model/messages";
import { PollOptions } from "../model/pollRoute";
import { useAirportSearch } from "../model/useAirportSearch";
import { RouteChanges, useNetwork } from "../model/useNetwork";
import { NewRouteForm } from "./NewRouteForm";
import { RouteList } from "./RouteList";

interface Props {
  /** Leaves for Home, telling it what changed so it can wait for its read model (via App). */
  onNavigateHome: (changes: RouteChanges) => void;
  /** Polling tuning; tests shorten it. */
  pollOptions?: Pick<PollOptions, "intervalMs" | "timeoutMs">;
  /** Search debounce; tests set 0. */
  searchDebounceMs?: number;
}

/** Open and manage routes. The page owns the hooks; the form, pickers and list only get props. */
export function NetworkPage({ onNavigateHome, pollOptions, searchDebounceMs }: Props) {
  const network = useNetwork(pollOptions);
  const fromSearch = useAirportSearch(searchDebounceMs);
  const toSearch = useAirportSearch(searchDebounceMs);
  const [closeErrors, setCloseErrors] = useState<Record<string, string>>({});
  const { close, changes } = network;

  useEffect(() => {
    document.getElementById("network-title")?.focus();
  }, []);

  const closeWithFeedback = useCallback(
    async (routeId: string) => {
      setCloseErrors(({ [routeId]: _dropped, ...rest }) => rest);
      const error = await close(routeId);
      if (error) setCloseErrors((e) => ({ ...e, [routeId]: errorMessage(error) }));
    },
    [close]
  );

  function goHome(event: MouseEvent<HTMLAnchorElement>) {
    // A plain click goes through App with the changes; modified clicks keep the browser's default.
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    onNavigateHome(changes);
  }

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back" onClick={goHome}>
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="network-title" className="network__title" tabIndex={-1}>
        Route network
      </h1>

      <section className="network__card">
        <NewRouteForm fromSearch={fromSearch} toSearch={toSearch} onSubmit={network.open} />
      </section>

      <section className="network__card" aria-labelledby="routes-title">
        <h2 id="routes-title" className="network__section-title">
          Your routes{network.list.status === "ready" ? ` (${network.routes.length})` : ""}
        </h2>
        {network.list.status === "loading" && (
          <p className="network__status" role="status">
            Loading your routes…
          </p>
        )}
        {network.list.status === "error" && (
          <div className="network__status">
            <p role="alert">{network.list.message}</p>
            <button type="button" className="button button--secondary" onClick={network.reload}>
              Try again
            </button>
          </div>
        )}
        {network.list.status === "ready" && (
          <RouteList
            routes={network.routes}
            slow={network.slow}
            closing={network.closing}
            closeErrors={closeErrors}
            onClose={closeWithFeedback}
            onRecheck={network.recheck}
          />
        )}
      </section>
    </main>
  );
}
