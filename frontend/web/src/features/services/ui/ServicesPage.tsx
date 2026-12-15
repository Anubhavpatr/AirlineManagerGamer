import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { CHARACTERISTIC_LABELS } from "../../operations/model/characteristics";
import { useGameClock } from "../../operations/model/useOperations";
import { ServiceCatalogueEntry, Services } from "../api/servicesApi";
import { cooldownFrom, errorMessage } from "../model/messages";
import { costPerPassengerText, effectText, groupLabel, nonZeroPoints, serviceLabel, servicesByGroup, settingEffect, signedPoints } from "../model/rules";
import { useChangeService, useServiceCatalogue, useServices } from "../model/useServices";
import { ServiceControl } from "./ServiceControl";

/** A rejection per service: the words and the 409's cooldown instant. */
type Rejections = Record<string, { message: string; until: string | null }>;

/**
 * Services (round 11, brief Part 3): twelve passenger services in three groups, each set from −2
 * (budget) to +2 (premium). Settings apply from the next game day; a service may change once per
 * game day. The page owns the hooks; the widgets only get props.
 */
export function ServicesPage() {
  const services = useServices();
  const catalogue = useServiceCatalogue();
  const gameClock = useGameClock();
  const { change, saving } = useChangeService();
  const [rejections, setRejections] = useState<Rejections>({});
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    document.getElementById("services-title")?.focus();
  }, []);

  const entries = useMemo(() => {
    const list: ServiceCatalogueEntry[] = catalogue.status === "ready" ? catalogue.data : [];
    return new Map(list.map((e) => [e.serviceId, e]));
  }, [catalogue]);

  async function apply(serviceId: string, label: string, setting: number) {
    setNotice(null);
    setRejections(({ [serviceId]: _r, ...rest }) => rest);
    const error = await change(serviceId, setting);
    if (error) setRejections((r) => ({ ...r, [serviceId]: { message: errorMessage(error), until: cooldownFrom(error) } }));
    else setNotice(`${label} changed. The new setting applies from the next game day.`);
  }

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="services-title" className="network__title" tabIndex={-1}>
        Services
      </h1>
      <p className="detail-section__hint">
        Each service moves one characteristic up and value for money down, or the other way round, and changes what every passenger costs. Settings apply from the next game day; a
        service can change once per game day. The outer settings are unlocked in <Link to={paths.research}>Research</Link>.
      </p>

      {notice && (
        <p className="fleet__notice" role="status">
          {notice}
        </p>
      )}

      {services.status === "loading" && (
        <p className="network__status" role="status">
          Loading your services…
        </p>
      )}
      {services.status === "error" && (
        <div className="network__status">
          <p className="network__error" role="alert">
            {errorMessage(services.error)}
          </p>
          <button type="button" className="button button--secondary button--small" onClick={services.reload}>
            Try again
          </button>
        </div>
      )}
      {catalogue.status === "error" && (
        <p className="route-card__note" role="status">
          The effect of each setting cannot be shown right now.{" "}
          <button type="button" className="button button--secondary button--small" onClick={catalogue.reload}>
            Try again
          </button>
        </p>
      )}

      {services.status === "ready" && (
        <>
          <ServicesTotals services={services.data} />
          {servicesByGroup(services.data.services).map(({ group, services: inGroup }) => (
            <section key={group} className="network__card" aria-labelledby={`services-group-${group}`} data-testid={`services-group-${group}`}>
              <h2 id={`services-group-${group}`} className="network__section-title">
                {groupLabel(group)}
              </h2>
              <div className="services__list">
                {inGroup.map((s) => {
                  const rejection = rejections[s.serviceId];
                  const entry = entries.get(s.serviceId);
                  return (
                    <ServiceControl
                      key={s.serviceId}
                      service={s}
                      label={serviceLabel(s.serviceId)}
                      previewOf={(setting) => (entry ? effectText(settingEffect(entry, setting)) : null)}
                      gameClock={gameClock}
                      rejectedUntil={rejection?.until ?? null}
                      saving={saving.has(s.serviceId)}
                      error={rejection?.message ?? null}
                      onApply={(setting) => void apply(s.serviceId, serviceLabel(s.serviceId), setting)}
                    />
                  );
                })}
              </div>
            </section>
          ))}
        </>
      )}
    </main>
  );
}

/** Today's totals: points per characteristic and the cost per passenger. */
function ServicesTotals({ services }: { services: Services }) {
  const points = nonZeroPoints(services.points);
  return (
    <section className="network__card" aria-labelledby="services-totals-title" data-testid="services-totals">
      <h2 id="services-totals-title" className="network__section-title">
        Today's totals
      </h2>
      {points.length === 0 ? (
        <p>No characteristic points from services: every service is at its standard setting.</p>
      ) : (
        <table className="services__totals">
          <caption className="visually-hidden">Characteristic points from services today</caption>
          <tbody>
            {points.map(({ characteristic, points: n }) => (
              <tr key={characteristic}>
                <th scope="row">{CHARACTERISTIC_LABELS[characteristic]}</th>
                <td>{signedPoints(n)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <p data-testid="services-cost">
        Cost per passenger: <strong>{costPerPassengerText(services.costPerPassenger)}</strong>
      </p>
    </section>
  );
}
