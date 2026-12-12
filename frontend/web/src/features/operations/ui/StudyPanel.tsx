import { useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Fares, SEAT_CLASSES, Study } from "../api/operationsApi";
import { CLASS_LABELS } from "../model/fares";
import { feeView } from "../model/fees";
import { ageText, errorMessage, STUDY_KIND_LABELS, studyCancelText } from "../model/messages";
import { RouteStudy } from "../model/useStudies";

/** The simulation fee (brief section B; the 202 names the real one). */
export const SIMULATION_FEE = 5_000;

interface Props {
  from: string;
  to: string;
  /** The fares typed in the form, or null while one of them is not allowed. */
  draftFares: Fares | null;
  state: RouteStudy;
  onSimulate: (fares: Fares) => void;
  onAudit: () => void;
  onRecheck: () => void;
}

/** The fee: "5,000 cash", or with a research discount "~~10,000~~ 7,000 cash (−30 %)". */
export function StudyFee({ study }: { study: Pick<Study, "cost" | "baseCost" | "discountPercent"> }) {
  const fee = feeView(study);
  if (!fee.discounted) return <>{`${formatAmount(fee.cost)} cash`}</>;
  return (
    <span className="study-fee" aria-label={`${formatAmount(fee.cost)} cash instead of ${formatAmount(fee.baseCost)}, ${fee.percent} % research discount`}>
      <s className="study-fee__base">{formatAmount(fee.baseCost)}</s> <strong>{formatAmount(fee.cost)} cash</strong>{" "}
      <span className="discount-badge">−{fee.percent} %</span>
    </span>
  );
}

type Confirming = { kind: "SIMULATION"; fares: Fares } | { kind: "AUDIT" } | null;

function StudyResultView({ study }: { study: Study }) {
  const r = study.result!;
  return (
    <div className="audit-result" role="group" aria-label={`${STUDY_KIND_LABELS[study.kind]} result`}>
      <p className="audit-result__when">
        {STUDY_KIND_LABELS[study.kind]} result{study.ageGameDays !== null ? `, ${ageText(study.ageGameDays)}` : ""}
        {study.gameDay ? ` (game day ${study.gameDay})` : ""}
      </p>
      <p className="audit-result__when">
        Fee: <StudyFee study={study} />
      </p>
      <table className="demand-table">
        <caption className="visually-hidden">{STUDY_KIND_LABELS[study.kind]} result per class</caption>
        <thead>
          <tr>
            <th scope="col">Class</th>
            <th scope="col">Ideal fare</th>
            <th scope="col">Demand per day</th>
            <th scope="col">Turnover per day</th>
          </tr>
        </thead>
        <tbody>
          {SEAT_CLASSES.map((c) => (
            <tr key={c}>
              <th scope="row">{CLASS_LABELS[c]}</th>
              <td>{formatAmount(r[c].idealFare)}</td>
              <td>{formatAmount(r[c].demand)}</td>
              <td>{formatAmount(r[c].turnover)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

const faresText = (f: Fares) => SEAT_CLASSES.map((c) => `${CLASS_LABELS[c]} ${formatAmount(f[c])}`).join(", ");

/**
 * Paid studies of one route: a simulation of the typed fares (not applied) and an audit of the
 * pair. Both cost cash, so each goes through a confirm step showing the fee; nothing runs while
 * typing. The followed study shows its progress, then its result and age.
 */
export function StudyPanel({ from, to, draftFares, state, onSimulate, onAudit, onRecheck }: Props) {
  const [confirming, setConfirming] = useState<Confirming>(null);
  const { study } = state;
  const pending = study?.status === "PENDING_PAYMENT";
  const busy = pending || state.requesting;
  const lastAuditCost = study?.kind === "AUDIT" ? study.cost : null;

  return (
    <section className="detail-section" aria-label={`Studies of ${from} → ${to}`}>
      <h4 className="detail-section__title">Studies</h4>
      {!study && <p className="detail-section__hint">A simulation tries the fares above without applying them. An audit shows the ideal fare per class.</p>}

      {pending &&
        (state.slow ? (
          <div className="route-card__note">
            <p>Still processing. The payment is taking longer than usual.</p>
            <button type="button" className="button button--secondary button--small" onClick={onRecheck}>
              Check again
            </button>
          </div>
        ) : (
          <p className="route-card__note" role="status">
            <span className="spinner" aria-hidden="true" /> {STUDY_KIND_LABELS[study.kind]} requested. Paying <StudyFee study={study} />…
          </p>
        ))}
      {study?.status === "CANCELLED" && (
        <p className="route-card__note route-card__note--bad" role="alert">{`The ${STUDY_KIND_LABELS[study.kind].toLowerCase()} was cancelled. ${studyCancelText(study.cancelReason)}`}</p>
      )}
      {study?.status === "COMPLETED" && study.result && <StudyResultView study={study} />}
      {state.error && (
        <p className="network__error" role="alert">
          {errorMessage(state.error)}
        </p>
      )}

      {confirming ? (
        <div className="route-card__confirm" role="group" aria-label={confirming.kind === "SIMULATION" ? "Confirm the simulation" : "Confirm the audit"}>
          <p>
            {confirming.kind === "SIMULATION"
              ? `Pay ${formatAmount(SIMULATION_FEE)} cash to simulate ${faresText(confirming.fares)}? The fares are not applied.`
              : `Pay for an audit of ${from} → ${to}? ${
                  lastAuditCost !== null ? `The last audit cost ${formatAmount(lastAuditCost)} cash.` : `The fee depends on ${to}'s traffic and is taken from your cash.`
                }`}
          </p>
          <button
            type="button"
            className="button button--primary button--small"
            disabled={busy}
            onClick={() => {
              setConfirming(null);
              if (confirming.kind === "SIMULATION") onSimulate(confirming.fares);
              else onAudit();
            }}
          >
            {confirming.kind === "SIMULATION" ? "Pay for the simulation" : "Pay for the audit"}
          </button>
          <button type="button" className="button button--secondary button--small" autoFocus onClick={() => setConfirming(null)}>
            Cancel
          </button>
        </div>
      ) : (
        <div className="route-card__actions study-actions">
          <button
            type="button"
            className="button button--secondary button--small"
            disabled={busy || draftFares === null}
            onClick={() => draftFares && setConfirming({ kind: "SIMULATION", fares: draftFares })}
          >
            Simulate these fares ({formatAmount(SIMULATION_FEE)} cash)
          </button>
          <button type="button" className="button button--secondary button--small" disabled={busy} onClick={() => setConfirming({ kind: "AUDIT" })}>
            {state.requesting ? "Requesting…" : "Audit this route"}
          </button>
        </div>
      )}
    </section>
  );
}
