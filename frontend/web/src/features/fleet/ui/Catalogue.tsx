import { useId } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { paths } from "../../../shared/routing/paths";
import { RouteView } from "../../network/api/networkApi";
import { AircraftModel } from "../api/fleetApi";
import { cargoText, isFreighter } from "../model/freighter";
import { haulClass, isModelLocked, lockedModelText, runwayText } from "../model/messages";
import { ActiveRoutesState } from "../model/useActiveRoutes";
import { CatalogueState } from "../model/useCatalogue";

interface Props {
  routes: ActiveRoutesState;
  /** The route the catalogue is checked against, or null for no fit check. */
  routeId: string | null;
  onRouteChange: (routeId: string | null) => void;
  fitsOnly: boolean;
  onFitsOnlyChange: (fitsOnly: boolean) => void;
  catalogue: CatalogueState;
  onRetry: () => void;
  onChoose: (model: AircraftModel) => void;
  /** Research names by id (round 8), to name what a locked model needs; ids are shown when missing. */
  researchNames?: ReadonlyMap<string, string>;
}

const NO_NAMES: ReadonlyMap<string, string> = new Map();

export const routeName = (route: Pick<RouteView, "from" | "to">) => `${route.from} → ${route.to}`;

/** Why a model does not fit, when the route's distance tells us; otherwise the runway is the cause. */
function misfitReason(model: AircraftModel, route: RouteView | undefined): string {
  if (route?.distanceKm != null && model.rangeKm < route.distanceKm) {
    return `Range too short for this route (${formatAmount(route.distanceKm)} km).`;
  }
  return "A runway on this route is too short for it.";
}

/** The aircraft catalogue, optionally checked against one of the player's active routes. */
export function Catalogue({ routes, routeId, onRouteChange, fitsOnly, onFitsOnlyChange, catalogue, onRetry, onChoose, researchNames = NO_NAMES }: Props) {
  const id = useId();
  const activeRoutes = routes.status === "ready" ? routes.routes : [];
  const route = activeRoutes.find((r) => r.routeId === routeId);
  const models = catalogue.status === "ready" ? catalogue.models.filter((m) => !fitsOnly || !routeId || m.fits === true) : [];

  return (
    <div className="catalogue">
      <div className="catalogue__filters">
        <div className="field">
          <label htmlFor={`${id}-route`}>Check against route</label>
          <select
            id={`${id}-route`}
            className="select"
            value={routeId ?? ""}
            disabled={routes.status !== "ready"}
            aria-describedby={`${id}-route-hint`}
            onChange={(e) => onRouteChange(e.target.value || null)}
          >
            <option value="">No route: show every model</option>
            {activeRoutes.map((r) => (
              <option key={r.routeId} value={r.routeId}>
                {routeName(r)}
                {r.distanceKm != null ? ` · ${formatAmount(r.distanceKm)} km` : ""}
              </option>
            ))}
          </select>
          <p id={`${id}-route-hint`} className="field__hint">
            {routes.status === "loading" && "Loading your routes…"}
            {routes.status === "error" && routes.message}
            {routes.status === "ready" &&
              (activeRoutes.length === 0 ? "You have no active routes yet. Open one on the Network page." : "Shows which models can fly it, and how often a week.")}
          </p>
        </div>
        <label className="checkbox">
          <input type="checkbox" checked={fitsOnly} disabled={!routeId} onChange={(e) => onFitsOnlyChange(e.target.checked)} />
          Only models that fit this route
        </label>
      </div>

      {catalogue.status === "loading" && (
        <p className="network__status" role="status">
          Loading the catalogue…
        </p>
      )}
      {catalogue.status === "error" && (
        <div className="network__status">
          <p role="alert">{catalogue.message}</p>
          <button type="button" className="button button--secondary" onClick={onRetry}>
            Try again
          </button>
        </div>
      )}
      {catalogue.status === "ready" && models.length === 0 && (
        <p className="network__empty">{fitsOnly && routeId ? "No model fits this route. Clear the filter to see them all." : "The catalogue is empty."}</p>
      )}
      {models.length > 0 && (
        <ul className="model-list" aria-label="Aircraft models">
          {models.map((model) => {
            const locked = isModelLocked(model);
            const freighter = isFreighter(model);
            const researchName = model.unlockResearchId ? (researchNames.get(model.unlockResearchId) ?? model.unlockResearchId) : null;
            return (
            <li key={model.modelId} className={`model-card${locked ? " model-card--locked" : ""}`} data-testid={`model-${model.modelId}`}>
              <div className="model-card__head">
                <h3 className="model-card__name">
                  {locked && (
                    <span className="lock" role="img" aria-label="Locked">
                      🔒{" "}
                    </span>
                  )}
                  {model.name} <span className="model-card__code">{model.modelId}</span>
                </h3>
                {routeId && model.fits !== null && (
                  <span className={`fit fit--${model.fits ? "yes" : "no"}`}>{model.fits ? "Fits this route" : "Does not fit"}</span>
                )}
              </div>
              <p className="model-card__maker">
                {model.maker} · {haulClass(model)}
                {freighter ? " freighter" : ""}
              </p>
              <dl className="route-card__facts">
                <div>
                  <dt>Price</dt>
                  <dd>{formatAmount(model.price)} cash</dd>
                </div>
                <div>
                  <dt>Range</dt>
                  <dd>{formatAmount(model.rangeKm)} km</dd>
                </div>
                <div>
                  <dt>Cruise</dt>
                  <dd>{formatAmount(model.cruiseKmh)} km/h</dd>
                </div>
                <div>
                  <dt>{freighter ? "Cargo" : "Cabin"}</dt>
                  <dd>
                    {freighter ? `${cargoText(model)} · no passengers` : `${model.cabinUnits} units · ≤ ${model.maxBusiness} Business · ≤ ${model.maxFirst} First`}
                  </dd>
                </div>
                <div>
                  <dt>Checks</dt>
                  <dd>
                    A {formatAmount(model.checkACost)} · D {formatAmount(model.checkDCost)}
                  </dd>
                </div>
              </dl>
              <p className="model-card__runway">{runwayText(model)}.</p>
              {routeId && model.fits === true && model.maxWeeklyRotations !== null && (
                <p className="model-card__rotations">
                  Up to {model.maxWeeklyRotations} round trip{model.maxWeeklyRotations === 1 ? "" : "s"} a week on {route ? routeName(route) : "this route"}.
                </p>
              )}
              {routeId && model.fits === false && <p className="model-card__misfit">{misfitReason(model, route)}</p>}
              {locked && (
                <p id={`${id}-${model.modelId}-lock`} className="model-card__lock">
                  {lockedModelText(researchName)}{" "}
                  <Link to={paths.research}>Go to research</Link>
                </p>
              )}
              <div className="route-card__actions">
                <button
                  type="button"
                  className="button button--primary button--small"
                  aria-label={`Buy ${model.name}`}
                  disabled={locked}
                  aria-describedby={locked ? `${id}-${model.modelId}-lock` : undefined}
                  onClick={() => onChoose(model)}
                >
                  {freighter ? "Buy freighter" : "Choose seats and buy"}
                </button>
              </div>
            </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
