import { useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { RouteStatus, RouteView } from "../api/networkApi";
import { cancelReasonText, STATUS_LABELS } from "../model/messages";

interface Props {
  routes: RouteView[];
  slow: ReadonlySet<string>;
  closing: ReadonlySet<string>;
  /** Last close error per route, in plain words. */
  closeErrors: Readonly<Record<string, string>>;
  onClose: (routeId: string) => void;
  onRecheck: (routeId: string) => void;
}

const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });
const when = (iso: string) => {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : dateTime.format(date);
};

export function StatusBadge({ status }: { status: RouteStatus }) {
  return <span className={`route-status route-status--${status.toLowerCase().replace("_", "-")}`}>{STATUS_LABELS[status]}</span>;
}

/** The player's routes with their status; ACTIVE ones can be closed after a confirmation. */
export function RouteList({ routes, slow, closing, closeErrors, onClose, onRecheck }: Props) {
  const [confirming, setConfirming] = useState<string | null>(null);

  if (routes.length === 0) {
    return <p className="network__empty">No routes yet. Pick two airports above to open your first one.</p>;
  }

  return (
    <ul className="route-list" aria-label="Your routes">
      {routes.map((route) => {
        const name = `${route.from} → ${route.to}`;
        const isClosing = closing.has(route.routeId);
        const error = closeErrors[route.routeId];
        return (
          <li key={route.routeId} className="route-card" data-testid={`route-${route.routeId}`}>
            <div className="route-card__head">
              <h3 className="route-card__name" aria-label={`${route.from} to ${route.to}`}>
                {name}
              </h3>
              <StatusBadge status={route.status} />
            </div>
            <dl className="route-card__facts">
              <div>
                <dt>Distance</dt>
                <dd>{route.distanceKm === null ? "—" : `${formatAmount(route.distanceKm)} km`}</dd>
              </div>
              <div>
                <dt>Opening cost</dt>
                <dd>{formatAmount(route.cost)} cash</dd>
              </div>
              <div>
                <dt>{route.openedAt ? "Opened" : "Requested"}</dt>
                <dd>{when(route.openedAt ?? route.requestedAt)}</dd>
              </div>
            </dl>

            {route.status === "PENDING_PAYMENT" &&
              (slow.has(route.routeId) ? (
                <div className="route-card__note">
                  <p>Still processing. The payment is taking longer than usual.</p>
                  <button type="button" className="button button--secondary button--small" onClick={() => onRecheck(route.routeId)}>
                    Check again
                  </button>
                </div>
              ) : (
                <p className="route-card__note" role="status">
                  <span className="spinner" aria-hidden="true" /> Waiting for the payment…
                </p>
              ))}
            {route.status === "CANCELLED" && <p className="route-card__note route-card__note--bad">{cancelReasonText(route.cancelReason)}</p>}

            {route.status === "ACTIVE" &&
              (confirming === route.routeId ? (
                <div className="route-card__confirm" role="group" aria-label={`Close ${name}?`}>
                  <p>Close {name}? The opening cost is not refunded.</p>
                  <button
                    type="button"
                    className="button button--danger button--small"
                    disabled={isClosing}
                    onClick={() => {
                      setConfirming(null);
                      onClose(route.routeId);
                    }}
                  >
                    Yes, close it
                  </button>
                  <button type="button" className="button button--secondary button--small" autoFocus onClick={() => setConfirming(null)}>
                    Keep route
                  </button>
                </div>
              ) : (
                <div className="route-card__actions">
                  <button
                    type="button"
                    className="button button--secondary button--small"
                    disabled={isClosing}
                    aria-label={`Close route ${route.from} to ${route.to}`}
                    onClick={() => setConfirming(route.routeId)}
                  >
                    {isClosing ? "Closing…" : "Close"}
                  </button>
                </div>
              ))}
            {error && (
              <p className="route-card__note route-card__note--bad" role="alert">
                {error}
              </p>
            )}
          </li>
        );
      })}
    </ul>
  );
}
