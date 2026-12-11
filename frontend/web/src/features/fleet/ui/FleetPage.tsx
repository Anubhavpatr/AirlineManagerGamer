import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { paths } from "../../../shared/routing/paths";
import { RouteView } from "../../network/api/networkApi";
import { Aircraft, AircraftModel, CheckType } from "../api/fleetApi";
import { errorMessage } from "../model/messages";
import { PollOptions } from "../model/pollAircraft";
import { useActiveRoutes } from "../model/useActiveRoutes";
import { useCatalogue } from "../model/useCatalogue";
import { useFleet } from "../model/useFleet";
import { AssignForm, RouteFit } from "./AssignForm";
import { BuyForm } from "./BuyForm";
import { CabinForm } from "./CabinForm";
import { Catalogue } from "./Catalogue";
import { Dialog } from "./Dialog";
import { FleetList } from "./FleetList";

interface Props {
  /** Polling tuning; tests shorten it. */
  pollOptions?: Pick<PollOptions, "intervalMs" | "timeoutMs">;
}

type OpenDialog = { kind: "buy"; model: AircraftModel } | { kind: "assign"; aircraftId: string } | { kind: "cabin"; aircraftId: string } | null;

/** Buy, configure, assign and maintain aircraft. The page owns every hook; the widgets only get props. */
export function FleetPage({ pollOptions }: Props) {
  const fleet = useFleet(pollOptions);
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

  const dialogAircraft = dialog && dialog.kind !== "buy" ? fleet.aircraft.find((a) => a.aircraftId === dialog.aircraftId) : undefined;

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
          onChoose={(model) => {
            setPageNotice(null);
            setDialog({ kind: "buy", model });
          }}
        />
      </section>

      {dialog?.kind === "buy" && (
        <Dialog title={`Buy ${dialog.model.name}`} onClose={() => setDialog(null)}>
          <BuyForm
            model={dialog.model}
            onCancel={() => setDialog(null)}
            onSubmit={async (cabin) => {
              const result = await fleet.buy({ modelId: dialog.model.modelId, ...cabin }, dialog.model);
              if (result.ok) {
                setDialog(null);
                setPageNotice(`Order placed: ${dialog.model.name} for ${formatAmount(result.accepted.price)} cash. It joins your fleet once the payment is confirmed.`);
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
    </main>
  );
}
