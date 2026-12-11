import { formatAmount } from "../../../shared/lib/format";
import { Hub, HubStatus } from "../api/networkApi";
import { acceptedCategoriesText } from "../model/market";
import { cancelReasonText, HUB_STATUS_LABELS } from "../model/messages";

interface Props {
  hubs: Hub[];
  slow: ReadonlySet<string>;
  onRecheck: (hubId: string) => void;
}

function HubStatusBadge({ status }: { status: HubStatus }) {
  return <span className={`route-status route-status--${status.toLowerCase().replace("_", "-")}`}>{HUB_STATUS_LABELS[status]}</span>;
}

/** The player's hubs with the facts the brief names: traffic, accepted aircraft, tax, routes, km. */
export function HubList({ hubs, slow, onRecheck }: Props) {
  return (
    <ul className="route-list" aria-label="Your hubs">
      {hubs.map((hub) => (
        <li key={hub.hubId} className="route-card" data-testid={`hub-${hub.hubId}`}>
          <div className="route-card__head">
            <h3 className="route-card__name">
              {hub.iata} <span className="hub-card__airport">{hub.name}</span>
            </h3>
            <HubStatusBadge status={hub.status} />
          </div>
          <p className="hub-card__place">
            {hub.city}, {hub.countryCode}
          </p>
          <dl className="route-card__facts">
            <div>
              <dt>Passengers / year</dt>
              <dd>{formatAmount(hub.annualPassengers)}</dd>
            </div>
            <div>
              <dt>Accepted aircraft</dt>
              <dd>{acceptedCategoriesText(hub.runwayCategory)}</dd>
            </div>
            <div>
              <dt>Tax per flight</dt>
              <dd>{formatAmount(hub.taxPerFlight)} cash</dd>
            </div>
            <div>
              <dt>Routes</dt>
              <dd>{hub.routeCount}</dd>
            </div>
            <div>
              <dt>Total route km</dt>
              <dd>{formatAmount(hub.totalRouteKm)} km</dd>
            </div>
            <div>
              <dt>Price</dt>
              <dd>{hub.free ? "Free" : `${formatAmount(hub.price)} cash`}</dd>
            </div>
          </dl>
          {hub.status === "PENDING_PAYMENT" &&
            (slow.has(hub.hubId) ? (
              <div className="route-card__note">
                <p>Still processing. The payment is taking longer than usual.</p>
                <button type="button" className="button button--secondary button--small" onClick={() => onRecheck(hub.hubId)}>
                  Check again
                </button>
              </div>
            ) : (
              <p className="route-card__note" role="status">
                <span className="spinner" aria-hidden="true" /> Waiting for the payment…
              </p>
            ))}
          {hub.status === "CANCELLED" && <p className="route-card__note route-card__note--bad">{cancelReasonText(hub.cancelReason, "hub")}</p>}
        </li>
      ))}
    </ul>
  );
}
