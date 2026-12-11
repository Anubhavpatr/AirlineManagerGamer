import { useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Audit } from "../api/networkApi";
import { cancelReasonText, errorMessage } from "../model/messages";
import { AuditState } from "../model/useAudit";
import { TrafficStars } from "./TrafficStars";

interface Props {
  from: string;
  to: string;
  audit: AuditState;
  onRequest: () => void;
  onRecheck: () => void;
}

const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });
const when = (iso: string | null) => {
  if (!iso) return "";
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : dateTime.format(date);
};

function AuditResultView({ audit }: { audit: Audit }) {
  const r = audit.result!;
  return (
    <div className="audit-result" aria-label="Audit result" role="group">
      <p className="audit-result__when">
        Audit of {audit.from} → {audit.to}
        {audit.completedAt ? `, ${when(audit.completedAt)}` : ""}
      </p>
      <dl className="route-card__facts">
        <div>
          <dt>Traffic</dt>
          <dd>
            <TrafficStars stars={r.trafficStars} />
          </dd>
        </div>
        <div>
          <dt>Tax per flight</dt>
          <dd>{formatAmount(r.taxPerFlight)} cash</dd>
        </div>
        <div>
          <dt>Route category</dt>
          <dd>Category {r.routeCategory}</dd>
        </div>
        <div>
          <dt>Distance</dt>
          <dd>{formatAmount(r.distanceKm)} km</dd>
        </div>
      </dl>
      <table className="demand-table">
        <caption>Weekly demand, passengers each way</caption>
        <thead>
          <tr>
            <th scope="col">Economy</th>
            <th scope="col">Business</th>
            <th scope="col">First</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td>{formatAmount(r.demandEconomy)}</td>
            <td>{formatAmount(r.demandBusiness)}</td>
            <td>{formatAmount(r.demandFirst)}</td>
          </tr>
        </tbody>
      </table>
    </div>
  );
}

/**
 * A paid look at the destination. The fee is the server's: the 202 names it, and a previous
 * audit's cost is shown before paying again. Results appear once the wallet has paid.
 */
export function AuditPanel({ from, to, audit, onRequest, onRecheck }: Props) {
  const [confirming, setConfirming] = useState(false);
  const { current, latestResult } = audit;
  const pending = current?.status === "PENDING_PAYMENT";
  const cancelledNewest = current?.status === "CANCELLED";

  return (
    <section className="detail-section" aria-labelledby="audit-title">
      <h4 id="audit-title" className="detail-section__title">
        External audit
      </h4>
      {audit.loading && (
        <p className="network__status" role="status">
          Looking for earlier audits…
        </p>
      )}
      {!audit.loading && !latestResult && !pending && (
        <p className="detail-section__hint">An audit shows the traffic, the tax per flight, the route category and the weekly demand per class.</p>
      )}
      {latestResult && <AuditResultView audit={latestResult} />}

      {pending &&
        (audit.slow ? (
          <div className="route-card__note">
            <p>Still processing. The payment is taking longer than usual.</p>
            <button type="button" className="button button--secondary button--small" onClick={onRecheck}>
              Check again
            </button>
          </div>
        ) : (
          <p className="route-card__note" role="status">
            <span className="spinner" aria-hidden="true" /> Audit requested. Paying {formatAmount(current!.cost)} cash…
          </p>
        ))}
      {cancelledNewest && <p className="route-card__note route-card__note--bad">{`The last audit was cancelled. ${cancelReasonText(current!.cancelReason, "audit")}`}</p>}
      {audit.error && (
        <p className="network__error" role="alert">
          {errorMessage(audit.error)}
        </p>
      )}

      {!pending &&
        (confirming ? (
          <div className="route-card__confirm" role="group" aria-label="Confirm the audit">
            <p>
              Pay for an audit of {from} → {to}?{" "}
              {audit.lastCost !== null
                ? `The last audit of this route cost ${formatAmount(audit.lastCost)} cash.`
                : `The fee depends on ${to}'s traffic and is taken from your cash.`}
            </p>
            <button
              type="button"
              className="button button--primary button--small"
              disabled={audit.requesting}
              onClick={() => {
                setConfirming(false);
                onRequest();
              }}
            >
              Pay for the audit
            </button>
            <button type="button" className="button button--secondary button--small" autoFocus onClick={() => setConfirming(false)}>
              Cancel
            </button>
          </div>
        ) : (
          <div className="route-card__actions">
            <button type="button" className="button button--secondary" disabled={audit.requesting || audit.loading} onClick={() => setConfirming(true)}>
              {audit.requesting ? "Requesting…" : latestResult ? "Audit again" : "Audit this route"}
            </button>
          </div>
        ))}
    </section>
  );
}
