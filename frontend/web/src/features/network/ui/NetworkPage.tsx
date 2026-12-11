import { MouseEvent, useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { errorMessage } from "../model/messages";
import { PollOptions } from "../model/pollRoute";
import { activeHubs, useHubs } from "../model/useHubs";
import { RouteChanges, useNetwork } from "../model/useNetwork";
import { NeedHubNotice } from "./NeedHubNotice";
import { RouteList } from "./RouteList";

interface Props {
  /** Leaves for Home, telling it what changed so it can wait for its read model (via App). */
  onNavigateHome: (changes: RouteChanges) => void;
  /** Polling tuning; tests shorten it. */
  pollOptions?: Pick<PollOptions, "intervalMs" | "timeoutMs">;
}

/**
 * The player's routes: list and close. New routes start at a hub, so the page links to the route
 * flow (/network/new) or, without an ACTIVE hub, to choosing the first hub. The page owns the
 * hooks; the list only gets props.
 */
export function NetworkPage({ onNavigateHome, pollOptions }: Props) {
  const network = useNetwork(pollOptions);
  const hubs = useHubs(pollOptions);
  const active = activeHubs(hubs.list);
  // Unknown (loading or unreadable) is not "no hub": the call to action needs a list that says so.
  const needsHub = hubs.list.status === "ready" && active.length === 0;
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

      <section className="network__card" aria-label="New routes">
        {needsHub ? (
          <NeedHubNotice />
        ) : (
          <div className="network__start">
            <p className="network__start-text">
              {active.length > 0
                ? `Routes start at your ${active.length === 1 ? `hub ${active[0]!.iata}` : `${active.length} hubs`}. Browse the world for a destination, audit it, and open it at the quoted price.`
                : "Routes start at one of your hubs. Browse the world for a destination, audit it, and open it at the quoted price."}
            </p>
            <div className="network__start-links">
              <Link to={paths.newRoute} className="button button--primary">
                Open a new route
              </Link>
              <Link to={paths.hubs} className="button button--secondary">
                Your hubs
              </Link>
            </div>
          </div>
        )}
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
