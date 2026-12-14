import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { paths } from "../../../shared/routing/paths";
import { RouteView } from "../../network/api/networkApi";
import { Aircraft, AircraftModel, CheckType, FLEET_ERRORS } from "../api/fleetApi";
import { errorMessage } from "../model/messages";
import { PollTuning } from "../../../shared/query/usePollUntilSettled";
import { useActiveRoutes } from "../model/useActiveRoutes";
import { useCatalogue } from "../model/useCatalogue";
import { useFleet } from "../model/useFleet";
import { useAircraftOrder } from "../model/useAircraftOrder";
import { orderStatusText, orderTone } from "../model/orders";
import { useAircraftSchedule } from "../model/useAircraftSchedule";
import { useSaleQuote } from "../model/useSaleQuote";
import { AssignForm, RouteFit } from "./AssignForm";
import { BuyForm } from "./BuyForm";
import { researchLabel, useResearchNames } from "../../research/model/useResearchNames";
import { CabinForm } from "./CabinForm";
import { Catalogue, routeName } from "./Catalogue";
import { Dialog } from "./Dialog";
import { FleetList } from "./FleetList";
import { ScheduleEditor } from "./ScheduleEditor";
import { SellForm } from "./SellForm";

interface Props {
  /** Polling tuning (payments and deliveries); tests shorten it. */
  pollOptions?: PollTuning;
  /** Debounce of the order quote; tests shorten it. */
  quoteDebounceMs?: number;
}

type OpenDialog =
  | { kind: "buy"; model: AircraftModel }
  | { kind: "assign"; aircraftId: string }
  | { kind: "cabin"; aircraftId: string }
  | { kind: "sell"; aircraftId: string }
  | { kind: "schedule"; aircraftId: string }
  | null;

/** Buy, configure, assign and maintain aircraft. The page owns every hook; the widgets only get props. */
export function FleetPage({ pollOptions, quoteDebounceMs }: Props) {
  const fleet = useFleet(pollOptions, pollOptions);
  const orders = useAircraftOrder(pollOptions);
  const followedOrder = orders.followed;
  const activeRoutes = useActiveRoutes();
  const [routeId, setRouteId] = useState<string | null>(null);
  const [fitsOnly, setFitsOnly] = useState(false);
  const catalogue = useCatalogue(routeId);
  const [dialog, setDialog] = useState<OpenDialog>(null);
  const [assignRouteId, setAssignRouteId] = useState<string | null>(null);
  const assignCatalogue = useCatalogue(assignRouteId, dialog?.kind === "assign" && assignRouteId !== null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [notices, setNotices] = useState<Record<string, string>>({});
  const [pageNotice, setPageNotice] = useState<string | null>(null);
  const [knownModels, setKnownModels] = useState<ReadonlyMap<string, AircraftModel>>(new Map());
  const saleQuote = useSaleQuote(dialog?.kind === "sell" ? dialog.aircraftId : null);
  const schedule = useAircraftSchedule(dialog?.kind === "schedule" ? dialog.aircraftId : null);

  useEffect(() => {
    document.getElementById("fleet-title")?.focus();
  }, []);

  // Model facts (limits, check costs) do not depend on the route: keep the last loaded set while the
  // catalogue reloads for another route.
  useEffect(() => {
    if (catalogue.state.status === "ready") setKnownModels(new Map(catalogue.state.models.map((m) => [m.modelId, m])));
  }, [catalogue.state]);

  const routes = activeRoutes.state.status === "ready" ? activeRoutes.state.routes : [];
  const routesById = useMemo(() => new Map<string, RouteView>(routes.map((r) => [r.routeId, r])), [routes]);
  // A route chosen for the catalogue that is no longer active falls back to "no route".
  useEffect(() => {
    if (activeRoutes.state.status === "ready" && routeId && !routesById.has(routeId)) setRouteId(null);
  }, [activeRoutes.state.status, routeId, routesById]);

  const catalogueModels = catalogue.state.status === "ready" ? catalogue.state.models : [];
  // Names of the researches that unlock models (round 8), read only when a model has one: for the
  // lock and for the server's fleet.model_locked when the catalogue was stale.
  const researchNames = useResearchNames(catalogueModels.some((m) => !!m.unlockResearchId));
  const researchNameOf = (model: AircraftModel) => (model.unlockResearchId ? researchLabel(model.unlockResearchId, researchNames) : null);

  const dialogAircraft = dialog && dialog.kind !== "buy" ? fleet.aircraft.find((a) => a.aircraftId === dialog.aircraftId) : undefined;
  const dialogName = dialogAircraft ? dialogAircraft.registration || dialogAircraft.modelName : "";

  const setOutcome = useCallback((id: string, outcome: { error?: string; notice?: string }) => {
    setErrors(({ [id]: _e, ...rest }) => (outcome.error ? { ...rest, [id]: outcome.error } : rest));
    setNotices(({ [id]: _n, ...rest }) => (outcome.notice ? { ...rest, [id]: outcome.notice } : rest));
  }, []);

  function openAssign(aircraft: Aircraft) {
    setOutcome(aircraft.aircraftId, {});
    setAssignRouteId(aircraft.assignment && routesById.has(aircraft.assignment.routeId) ? aircraft.assignment.routeId : (routes[0]?.routeId ?? null));
    setDialog({ kind: "assign", aircraftId: aircraft.aircraftId });
  }

  async function unassign(aircraft: Aircraft) {
    setOutcome(aircraft.aircraftId, {});
    const error = await fleet.unassign(aircraft.aircraftId);
    setOutcome(aircraft.aircraftId, error ? { error: errorMessage(error) } : { notice: "Unassigned." });
  }

  async function check(aircraft: Aircraft, type: CheckType) {
    setOutcome(aircraft.aircraftId, {});
    const result = await fleet.check(aircraft.aircraftId, type);
    setOutcome(
      aircraft.aircraftId,
      result.ok ? { notice: `Check ${result.accepted.check} ordered for ${formatAmount(result.accepted.cost)} cash.` } : { error: errorMessage(result.error) }
    );
  }

  /** Sells for the quoted value; when the value moved meanwhile, re-quotes and asks again. */
  async function sell(aircraft: Aircraft, minValue: number): Promise<string | null> {
    const result = await fleet.sell(aircraft.aircraftId, minValue);
    if (result.ok) {
      setDialog(null);
      setPageNotice(`Sold ${aircraft.registration || aircraft.modelName} for ${formatAmount(result.accepted.value)} cash. The cash reaches your wallet shortly.`);
      return null;
    }
    if (result.error.code === FLEET_ERRORS.saleValueChanged) {
      const fresh = await saleQuote.requote();
      return fresh
        ? `The sale value changed from ${formatAmount(minValue)} to ${formatAmount(fresh.value)} cash. Confirm again to sell for the new value.`
        : errorMessage(result.error);
    }
    return errorMessage(result.error);
  }

  const fitFor = (aircraft: Aircraft): RouteFit => {
    const state = assignCatalogue.state;
    if (state.status === "error") return { status: "error", message: state.message };
    if (state.status !== "ready") return { status: "loading" };
    const model = state.models.find((m) => m.modelId === aircraft.modelId);
    if (!model) return { status: "error", message: "This aircraft's model is missing from the catalogue." };
    return { status: "ready", fits: model.fits === true, maxWeeklyRotations: model.maxWeeklyRotations ?? 0 };
  };

  return (
    <main className="network fleet">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="fleet-title" className="network__title" tabIndex={-1}>
        Fleet
      </h1>
      {pageNotice && (
        <p className="new-route__accepted fleet__notice" role="status">
          {pageNotice}
        </p>
      )}

      {followedOrder && (
        <div className="fleet-order" data-testid="order-status">
          {followedOrder.slow ? (
            <div className="route-card__note">
              <p>Still processing. The order of {followedOrder.order.quantity} {followedOrder.modelName} is taking longer than usual.</p>
              <button type="button" className="button button--secondary button--small" onClick={orders.recheck}>
                Check again
              </button>
            </div>
          ) : (
            <p
              className={`route-card__note${orderTone(followedOrder.order.status) === "bad" ? " route-card__note--bad" : ""}`}
              role={orderTone(followedOrder.order.status) === "bad" ? "alert" : "status"}
              data-status={followedOrder.order.status}
            >
              {orderTone(followedOrder.order.status) === "busy" && <span className="spinner" aria-hidden="true" />}
              {orderStatusText(followedOrder.order, followedOrder.modelName)}
              {orderTone(followedOrder.order.status) !== "busy" && (
                <button type="button" className="button button--secondary button--small" onClick={orders.dismiss}>
                  Dismiss
                </button>
              )}
            </p>
          )}
        </div>
      )}

      <section className="network__card" aria-labelledby="aircraft-title">
        <h2 id="aircraft-title" className="network__section-title">
          Your aircraft{fleet.list.status === "ready" ? ` (${fleet.aircraft.length})` : ""}
        </h2>
        {fleet.list.status === "loading" && (
          <p className="network__status" role="status">
            Loading your fleet…
          </p>
        )}
        {fleet.list.status === "error" && (
          <div className="network__status">
            <p role="alert">{fleet.list.message}</p>
            <button type="button" className="button button--secondary" onClick={fleet.reload}>
              Try again
            </button>
          </div>
        )}
        {fleet.list.status === "ready" && (
          <FleetList
            aircraft={fleet.aircraft}
            models={knownModels}
            routes={routesById}
            routesReady={activeRoutes.state.status === "ready"}
            slow={fleet.slow}
            busy={fleet.busy}
            errors={errors}
            notices={notices}
            onAssign={openAssign}
            onUnassign={unassign}
            onReconfigure={(a) => {
              setOutcome(a.aircraftId, {});
              setDialog({ kind: "cabin", aircraftId: a.aircraftId });
            }}
            onCheck={check}
            onSell={(a) => {
              setOutcome(a.aircraftId, {});
              setPageNotice(null);
              setDialog({ kind: "sell", aircraftId: a.aircraftId });
            }}
            onSchedule={(a) => {
              setOutcome(a.aircraftId, {});
              setDialog({ kind: "schedule", aircraftId: a.aircraftId });
            }}
            onRecheck={fleet.recheck}
          />
        )}
      </section>

      <section className="network__card" aria-labelledby="catalogue-title">
        <h2 id="catalogue-title" className="network__section-title">
          Buy aircraft
        </h2>
        <Catalogue
          routes={activeRoutes.state}
          routeId={routeId}
          onRouteChange={(next) => {
            setRouteId(next);
            if (!next) setFitsOnly(false);
          }}
          fitsOnly={fitsOnly}
          onFitsOnlyChange={setFitsOnly}
          catalogue={catalogue.state}
          onRetry={catalogue.reload}
          researchNames={researchNames}
          onChoose={(model) => {
            setPageNotice(null);
            if (followedOrder && orderTone(followedOrder.order.status) !== "busy") orders.dismiss();
            setDialog({ kind: "buy", model });
          }}
        />
      </section>

      {dialog?.kind === "buy" && (
        <Dialog title={`Buy ${dialog.model.name}`} onClose={() => setDialog(null)}>
          <BuyForm
            model={dialog.model}
            lockedResearchName={researchNameOf(dialog.model)}
            quoteDebounceMs={quoteDebounceMs}
            onCancel={() => setDialog(null)}
            onSubmit={async (cabin, quantity) => {
              if (quantity > 1) {
                const placed = await orders.place({ modelId: dialog.model.modelId, ...cabin, quantity }, dialog.model.name);
                if (placed.ok) setDialog(null);
                return placed;
              }
              const result = await fleet.buy({ modelId: dialog.model.modelId, ...cabin }, dialog.model);
              if (result.ok) {
                setDialog(null);
                setPageNotice(`Order placed: ${dialog.model.name} for ${formatAmount(result.accepted.price)} cash. Once the payment is confirmed it is delivered to your hub.`);
              }
              return result;
            }}
          />
        </Dialog>
      )}

      {dialog?.kind === "assign" && dialogAircraft && assignRouteId && (
        <Dialog title={`${dialogAircraft.assignment ? "Reassign" : "Assign"} ${dialogAircraft.registration || dialogAircraft.modelName}`} onClose={() => setDialog(null)}>
          <AssignForm
            aircraft={dialogAircraft}
            routes={routes}
            routeId={assignRouteId}
            onRouteChange={setAssignRouteId}
            fit={fitFor(dialogAircraft)}
            onCancel={() => setDialog(null)}
            onSubmit={async (assignment) => {
              const error = await fleet.assign(dialogAircraft.aircraftId, assignment);
              if (error) return errorMessage(error);
              setDialog(null);
              const route = routesById.get(assignment.routeId);
              setOutcome(dialogAircraft.aircraftId, { notice: `Assigned to ${route ? `${route.from} → ${route.to}` : "the route"}.` });
              return null;
            }}
          />
        </Dialog>
      )}

      {dialog?.kind === "cabin" && dialogAircraft && knownModels.get(dialogAircraft.modelId) && (
        <Dialog title={`Cabin of ${dialogAircraft.registration || dialogAircraft.modelName}`} onClose={() => setDialog(null)}>
          <CabinForm
            aircraft={dialogAircraft}
            limits={knownModels.get(dialogAircraft.modelId)!}
            onCancel={() => setDialog(null)}
            onSubmit={async (cabin) => {
              const error = await fleet.reconfigure(dialogAircraft.aircraftId, cabin);
              if (!error) {
                setDialog(null);
                setOutcome(dialogAircraft.aircraftId, { notice: "Cabin saved." });
              }
              return error;
            }}
          />
        </Dialog>
      )}

      {dialog?.kind === "sell" && dialogAircraft && (
        <Dialog title={`Sell ${dialogName}`} onClose={() => setDialog(null)}>
          <SellForm
            aircraft={dialogAircraft}
            quote={saleQuote.state}
            onRetryQuote={() => void saleQuote.requote()}
            onSell={(minValue) => sell(dialogAircraft, minValue)}
            onCancel={() => setDialog(null)}
          />
        </Dialog>
      )}

      {dialog?.kind === "schedule" && dialogAircraft && (
        <Dialog title={`Schedule of ${dialogName}`} onClose={() => setDialog(null)} wide>
          {schedule.status === "loading" && (
            <p className="network__status" role="status">
              <span className="spinner" aria-hidden="true" /> Loading the schedule…
            </p>
          )}
          {schedule.status === "error" && (
            <p className="route-card__note route-card__note--bad" role="alert">
              {schedule.message}
            </p>
          )}
          {schedule.status === "unavailable" && (
            <p className="network__status" role="status">
              The weekly calendar is not available for this aircraft yet. Its weekly rotations still apply.
            </p>
          )}
          {schedule.status === "ready" && (
            <ScheduleEditor
              routeLabel={routesById.get(schedule.routeId) ? routeName(routesById.get(schedule.routeId)!) : "this route"}
              initial={schedule.departures}
              roundTripMinutes={schedule.roundTripMinutes}
              onCancel={() => setDialog(null)}
              onSave={async (departures) => {
                const error = await fleet.schedule(dialogAircraft.aircraftId, { routeId: schedule.routeId, departures });
                if (error) return errorMessage(error);
                setDialog(null);
                setOutcome(dialogAircraft.aircraftId, {
                  notice: `Schedule saved: ${departures.length} departure${departures.length === 1 ? "" : "s"} a week.`
                });
                return null;
              }}
            />
          )}
        </Dialog>
      )}
    </main>
  );
}
