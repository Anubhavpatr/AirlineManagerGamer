import { FormEvent, useEffect, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { RouteView } from "../../network/api/networkApi";
import { Aircraft, AssignRequest } from "../api/fleetApi";
import { routeName } from "./Catalogue";

/** What the catalogue says about the aircraft's model on the chosen route. */
export type RouteFit =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; fits: boolean; maxWeeklyRotations: number };

interface Props {
  aircraft: Aircraft;
  routes: RouteView[];
  routeId: string;
  onRouteChange: (routeId: string) => void;
  fit: RouteFit;
  /** Resolves to an error in plain words, or null on success (the page closes the form). */
  onSubmit: (assignment: AssignRequest) => Promise<string | null>;
  onCancel: () => void;
}

const clamp = (n: number, min: number, max: number) => Math.min(max, Math.max(min, n));

/** Route picker and a weekly rotations stepper capped by the model's limit on that route. */
export function AssignForm({ aircraft, routes, routeId, onRouteChange, fit, onSubmit, onCancel }: Props) {
  const id = useId();
  const [rotations, setRotations] = useState(() => aircraft.assignment?.weeklyRotations ?? 1);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const max = fit.status === "ready" && fit.fits ? fit.maxWeeklyRotations : 0;
  const route = routes.find((r) => r.routeId === routeId);

  // Keep the count inside the cap of the route just picked.
  useEffect(() => {
    if (fit.status === "ready" && max > 0) setRotations((r) => clamp(r, 1, max));
  }, [fit.status, max]);

  const canSubmit = fit.status === "ready" && max >= 1 && rotations >= 1 && rotations <= max && !sending;
  const isSame = aircraft.assignment?.routeId === routeId && aircraft.assignment.weeklyRotations === rotations;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!canSubmit || isSame) return;
    setSending(true);
    setError(null);
    const message = await onSubmit({ routeId, weeklyRotations: rotations });
    if (message) {
      setSending(false);
      setError(message);
    }
  }

  return (
    <form className="assign-form" onSubmit={submit} noValidate>
      <div className="field">
        <label htmlFor={`${id}-route`}>Route</label>
        <select id={`${id}-route`} className="select" value={routeId} disabled={sending} onChange={(e) => onRouteChange(e.target.value)}>
          {routes.map((r) => (
            <option key={r.routeId} value={r.routeId}>
              {routeName(r)}
              {r.distanceKm != null ? ` · ${formatAmount(r.distanceKm)} km` : ""}
            </option>
          ))}
        </select>
      </div>

      <div className="field">
        <label htmlFor={`${id}-rotations`}>Weekly rotations</label>
        <div className="stepper">
          <button
            type="button"
            className="stepper__button"
            aria-label="One rotation fewer"
            disabled={sending || max < 1 || rotations <= 1}
            onClick={() => setRotations((r) => clamp(r - 1, 1, max))}
          >
            −
          </button>
          <input
            id={`${id}-rotations`}
            type="number"
            inputMode="numeric"
            min={1}
            max={Math.max(1, max)}
            step={1}
            value={rotations}
            disabled={sending || max < 1}
            aria-describedby={`${id}-rotations-hint`}
            onChange={(e) => {
              const n = Math.floor(Number(e.target.value));
              if (Number.isFinite(n)) setRotations(clamp(n, 1, Math.max(1, max)));
            }}
          />
          <button
            type="button"
            className="stepper__button"
            aria-label="One rotation more"
            disabled={sending || max < 1 || rotations >= max}
            onClick={() => setRotations((r) => clamp(r + 1, 1, max))}
          >
            +
          </button>
        </div>
        <p id={`${id}-rotations-hint`} className="field__hint" role="status">
          {fit.status === "loading" && "Checking this route…"}
          {fit.status === "error" && fit.message}
          {fit.status === "ready" &&
            (!fit.fits
              ? `${aircraft.modelName} cannot fly ${route ? routeName(route) : "this route"}: its range or a runway is too short.`
              : max < 1
                ? "Not even one round trip fits in a week on this route."
                : `Round trips a week, 1 to ${max} on this route.`)}
        </p>
      </div>

      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <div className="profile__actions">
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className="button button--primary" disabled={!canSubmit || isSame}>
          {sending ? "Saving…" : aircraft.assignment ? "Reassign" : "Assign"}
        </button>
      </div>
    </form>
  );
}
