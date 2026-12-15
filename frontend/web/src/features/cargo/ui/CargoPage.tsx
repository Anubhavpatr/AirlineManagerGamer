import { ReactNode, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { paths } from "../../../shared/routing/paths";
import { Loadable, useGameClock } from "../../operations/model/useOperations";
import { ServiceControl } from "../../services/ui/ServiceControl";
import { CargoOverview } from "../api/cargoApi";
import { cooldownFrom, errorMessage } from "../model/messages";
import { cargoGroupLabel, cargoServiceLabel, cargoServicesByGroup, cargoSettingText, serviceCostPerTonne } from "../model/rules";
import { useCargoOverview, useCargoResults, useCargoServices, useChangeCargoService, useSetCargoRate } from "../model/useCargo";
import { CargoResultsTable } from "./CargoResultsTable";
import { CargoRoutes } from "./CargoRoutes";
import { CargoSummary } from "./CargoSummary";
import { RateForm } from "./RateForm";

/**
 * Cargo (round 13, brief Part 3): locked until the cargo option is researched; then the two
 * characteristics, the market and rate of every route, the six cargo services and the last cargo days.
 */
export function CargoPage() {
  const overview = useCargoOverview();

  useEffect(() => {
    document.getElementById("cargo-title")?.focus();
  }, []);

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="cargo-title" className="network__title" tabIndex={-1}>
        Cargo
      </h1>
      <Loaded state={overview} loading="Loading your cargo…">
        {(data) => (data.unlocked ? <UnlockedCargo overview={data} /> : <LockedCargo />)}
      </Loaded>
    </main>
  );
}

function LockedCargo() {
  return (
    <section className="network__card" aria-labelledby="cargo-locked-title" data-testid="cargo-locked">
      <h2 id="cargo-locked-title" className="network__section-title">
        <span aria-hidden="true">🔒</span> Cargo is locked
      </h2>
      <p>
        Finish the cargo option in the general research first. You can then set a freight rate per route, run cargo services, and research freighters to carry the goods.{" "}
        <Link to={paths.research}>Go to Research</Link>
      </p>
    </section>
  );
}

/** A rejection per route or service: the words and the 409's cooldown instant. */
type Rejections = Record<string, { message: string; until: string | null }>;

/** Mounted only once unlocked, so a locked player's page reads nothing but the overview (decision 3). */
function UnlockedCargo({ overview }: { overview: CargoOverview }) {
  const services = useCargoServices();
  const results = useCargoResults();
  const gameClock = useGameClock();
  const rates = useSetCargoRate();
  const changes = useChangeCargoService();
  const [rejections, setRejections] = useState<Rejections>({});
  const [notice, setNotice] = useState<string | null>(null);

  async function apply(id: string, change: () => Promise<ApiError | null>, done: string) {
    setNotice(null);
    setRejections(({ [id]: _r, ...rest }) => rest);
    const error = await change();
    if (error) setRejections((r) => ({ ...r, [id]: { message: errorMessage(error), until: cooldownFrom(error) } }));
    else setNotice(done);
  }

  return (
    <>
      <p className="detail-section__hint">
        Freighters carry goods on your routes. Rates and services apply from the next game day; each can change once per game day.
        {overview.gameDay === null ? " The game clock has not started yet." : ` Today is ${overview.gameDay}.`}
      </p>
      {notice && (
        <p className="fleet__notice" role="status">
          {notice}
        </p>
      )}

      <CargoSummary overview={overview} />

      <section className="network__card" aria-labelledby="cargo-routes-title">
        <h2 id="cargo-routes-title" className="network__section-title">
          Markets and rates
        </h2>
        <CargoRoutes
          routes={overview.routes}
          renderEditor={(route) => (
            <RateForm
              route={route}
              characteristics={overview.characteristics}
              gameClock={gameClock}
              rejectedUntil={rejections[route.routeId]?.until ?? null}
              saving={rates.saving.has(route.routeId)}
              error={rejections[route.routeId]?.message ?? null}
              onSave={(rate) =>
                void apply(route.routeId, () => rates.save(route.routeId, rate), `Rate of ${route.from} → ${route.to} changed. It applies from the next game day.`)
              }
            />
          )}
        />
      </section>

      <section className="network__card" aria-labelledby="cargo-services-title">
        <h2 id="cargo-services-title" className="network__section-title">
          Cargo services
        </h2>
        <Loaded state={services} loading="Loading your cargo services…">
          {(data) => (
            <>
              <p className="detail-section__hint">
                Today's services cost <strong data-testid="cargo-service-cost">{serviceCostPerTonne(data.services)} cash</strong> per tonne carried. The outer settings are unlocked
                in <Link to={paths.research}>Research</Link>.
              </p>
              {cargoServicesByGroup(data.services).map(({ group, services: inGroup }) => (
                <div key={group} role="group" aria-labelledby={`cargo-group-${group}`} data-testid={`cargo-group-${group}`}>
                  <h3 id={`cargo-group-${group}`} className="detail-section__title">
                    {cargoGroupLabel(group)}
                  </h3>
                  <div className="services__list">
                    {inGroup.map((s) => {
                      const label = cargoServiceLabel(s.serviceId);
                      return (
                        <ServiceControl
                          key={s.serviceId}
                          service={s}
                          label={label}
                          previewOf={(setting) => cargoSettingText(s, setting)}
                          gameClock={gameClock}
                          rejectedUntil={rejections[s.serviceId]?.until ?? null}
                          saving={changes.saving.has(s.serviceId)}
                          error={rejections[s.serviceId]?.message ?? null}
                          onApply={(setting) =>
                            void apply(s.serviceId, () => changes.change(s.serviceId, setting), `${label} changed. The new setting applies from the next game day.`)
                          }
                        />
                      );
                    })}
                  </div>
                </div>
              ))}
            </>
          )}
        </Loaded>
      </section>

      <section className="network__card" aria-labelledby="cargo-results-title">
        <h2 id="cargo-results-title" className="network__section-title">
          Last cargo days
        </h2>
        <Loaded state={results} loading="Loading the cargo results…">
          {(data) => <CargoResultsTable results={data} />}
        </Loaded>
      </section>
    </>
  );
}

/** Loading, error with Try again, or the data. */
function Loaded<T>({ state, loading, children }: { state: Loadable<T>; loading: string; children: (data: T) => ReactNode }) {
  if (state.status === "loading") {
    return (
      <p className="network__status" role="status">
        {loading}
      </p>
    );
  }
  if (state.status === "error") {
    return (
      <div className="network__status">
        <p className="network__error" role="alert">
          {errorMessage(state.error)}
        </p>
        <button type="button" className="button button--secondary button--small" onClick={state.reload}>
          Try again
        </button>
      </div>
    );
  }
  return <>{children(state.data)}</>;
}
