import { useId } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { RouteView } from "../../network/api/networkApi";
import { Aircraft, AircraftModel, AircraftStatus, CheckType } from "../api/fleetApi";
import { ageBandText, cancelReasonText, STATUS_LABELS, WEAR_NO_TAKEOFF } from "../model/messages";
import { routeName } from "./Catalogue";
import { WearBar } from "./WearBar";

interface Props {
  aircraft: Aircraft[];
  /** Catalogue models by id, for check costs and cabin limits; may be empty while loading. */
  models: ReadonlyMap<string, AircraftModel>;
  /** The player's active routes by id, to name assignments. */
  routes: ReadonlyMap<string, RouteView>;
  /** False until the active routes are known. */
  routesReady: boolean;
  slow: ReadonlySet<string>;
  busy: ReadonlySet<string>;
  /** Last action error per aircraft, in plain words. */
  errors: Readonly<Record<string, string>>;
  /** Last action confirmation per aircraft, in plain words. */
  notices: Readonly<Record<string, string>>;
  onAssign: (aircraft: Aircraft) => void;
  onUnassign: (aircraft: Aircraft) => void;
  onReconfigure: (aircraft: Aircraft) => void;
  onCheck: (aircraft: Aircraft, type: CheckType) => void;
  onRecheck: (aircraftId: string) => void;
}

export function AircraftStatusBadge({ status }: { status: AircraftStatus }) {
  return <span className={`route-status aircraft-status--${status.toLowerCase().replace("_", "-")}`}>{STATUS_LABELS[status]}</span>;
}

const seats = (a: Aircraft) => `${a.economy} Economy · ${a.business} Business · ${a.first} First`;

/** The player's aircraft with condition, assignment and actions. */
export function FleetList(props: Props) {
  if (props.aircraft.length === 0) {
    return <p className="network__empty">No aircraft yet. Pick a model from the catalogue to buy your first one.</p>;
  }
  return (
    <ul className="route-list" aria-label="Your aircraft">
      {props.aircraft.map((a) => (
        <AircraftCard key={a.aircraftId} {...props} aircraft={a} />
      ))}
    </ul>
  );
}

function AircraftCard({
  aircraft: a,
  models,
  routes,
  routesReady,
  slow,
  busy,
  errors,
  notices,
  onAssign,
  onUnassign,
  onReconfigure,
  onCheck,
  onRecheck
}: Omit<Props, "aircraft"> & { aircraft: Aircraft }) {
  const id = useId();
  const name = a.registration || "New aircraft";
  const model = models.get(a.modelId);
  const isBusy = busy.has(a.aircraftId);
  const assignedRoute = a.assignment ? routes.get(a.assignment.routeId) : undefined;
  const inService = a.status === "IN_SERVICE";

  const assignBlock = !routesReady
    ? "Loading your routes…"
    : routes.size === 0
      ? "Open a route on the Network page first."
      : a.wearPercent >= WEAR_NO_TAKEOFF
        ? "Too worn to fly: run a check first."
        : null;
  const cabinBlock = a.assignment ? "Unassign the aircraft to change its cabin." : !model ? "Loading the catalogue…" : null;
  const checkBlock = a.pendingCheck ? `Check ${a.pendingCheck} is waiting for payment.` : null;
  const reasons = [assignBlock, cabinBlock, checkBlock].filter((r, i, all): r is string => r !== null && all.indexOf(r) === i);
  const reasonsId = `${id}-reasons`;
  const describedBy = (blocked: string | null) => (blocked ? reasonsId : undefined);

  return (
    <li className="route-card aircraft-card" data-testid={`aircraft-${a.aircraftId}`}>
      <div className="route-card__head">
        <h3 className="route-card__name">
          {name} <span className="model-card__code">{a.modelName}</span>
        </h3>
        <AircraftStatusBadge status={a.status} />
      </div>

      <dl className="route-card__facts">
        <div>
          <dt>Seats</dt>
          <dd>{seats(a)}</dd>
        </div>
        {inService && (
          <>
            <div>
              <dt>Age</dt>
              <dd>{ageBandText(a.ageBand)}</dd>
            </div>
            <div>
              <dt>Assignment</dt>
              <dd>
                {a.assignment
                  ? `${assignedRoute ? routeName(assignedRoute) : "A route that is no longer active"} · ${a.assignment.weeklyRotations} rotation${
                      a.assignment.weeklyRotations === 1 ? "" : "s"
                    } a week`
                  : "Unassigned"}
              </dd>
            </div>
          </>
        )}
        {!inService && (
          <div>
            <dt>Price</dt>
            <dd>{formatAmount(a.price)} cash</dd>
          </div>
        )}
      </dl>
      {inService && <WearBar percent={a.wearPercent} />}

      {a.status === "PENDING_PAYMENT" &&
        (slow.has(a.aircraftId) ? (
          <div className="route-card__note">
            <p>Still processing. The payment is taking longer than usual.</p>
            <button type="button" className="button button--secondary button--small" onClick={() => onRecheck(a.aircraftId)}>
              Check again
            </button>
          </div>
        ) : (
          <p className="route-card__note" role="status">
            <span className="spinner" aria-hidden="true" /> Waiting for the payment…
          </p>
        ))}
      {inService &&
        a.pendingCheck &&
        (slow.has(a.aircraftId) ? (
          <div className="route-card__note">
            <p>Check {a.pendingCheck}: still processing. The payment is taking longer than usual.</p>
            <button type="button" className="button button--secondary button--small" onClick={() => onRecheck(a.aircraftId)}>
              Check again
            </button>
          </div>
        ) : (
          <p className="route-card__note" role="status">
            <span className="spinner" aria-hidden="true" /> Check {a.pendingCheck} requested, waiting for the payment…
          </p>
        ))}
      {a.status === "CANCELLED" && <p className="route-card__note route-card__note--bad">{cancelReasonText(a.cancelReason)}</p>}

      {inService && (
        <div className="aircraft-card__actions" role="group" aria-label={`Actions for ${name}`}>
          <button
            type="button"
            className="button button--primary button--small"
            disabled={isBusy || assignBlock !== null}
            aria-describedby={describedBy(assignBlock)}
            onClick={() => onAssign(a)}
          >
            {a.assignment ? "Reassign" : "Assign"}
          </button>
          {a.assignment && (
            <button type="button" className="button button--secondary button--small" disabled={isBusy} onClick={() => onUnassign(a)}>
              Unassign
            </button>
          )}
          <button
            type="button"
            className="button button--secondary button--small"
            disabled={isBusy || cabinBlock !== null}
            aria-describedby={describedBy(cabinBlock)}
            onClick={() => onReconfigure(a)}
          >
            Reconfigure cabin
          </button>
          {(["A", "D"] as const).map((type) => {
            const cost = model ? (type === "A" ? model.checkACost : model.checkDCost) : null;
            return (
              <button
                key={type}
                type="button"
                className="button button--secondary button--small"
                disabled={isBusy || checkBlock !== null}
                aria-describedby={describedBy(checkBlock)}
                title={type === "A" ? "Clears wear" : "Clears wear and resets age"}
                onClick={() => onCheck(a, type)}
              >
                Check {type}
                {cost !== null ? ` · ${formatAmount(cost)} cash` : ""}
              </button>
            );
          })}
        </div>
      )}
      {inService && reasons.length > 0 && (
        <p id={reasonsId} className="aircraft-card__reasons">
          {reasons.join(" ")}
        </p>
      )}
      {notices[a.aircraftId] && (
        <p className="route-card__note" role="status">
          {notices[a.aircraftId]}
        </p>
      )}
      {errors[a.aircraftId] && (
        <p className="route-card__note route-card__note--bad" role="alert">
          {errors[a.aircraftId]}
        </p>
      )}
    </li>
  );
}
