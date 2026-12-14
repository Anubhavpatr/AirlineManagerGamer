import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Loan } from "../api/bankingApi";
import { extendBlockedReason, installmentStatusText, isLoanOpen, LOAN_STATUS_LABELS, remainingOf, repaymentDraftError, weeklyPaymentAfterRepayment } from "../model/loans";
import { LOAN_KIND_LABELS, loanForecastText, loanKindOf } from "../model/rating";
import { formatRate } from "../model/rates";
import { InstallmentsState } from "../model/useLoanDetail";

interface Props {
  loan: Loan;
  bankName: string;
  /** The cash balance, or null when unknown. */
  cash: number | null;
  waiting: boolean;
  slow: boolean;
  busy: boolean;
  /** The installments while the disclosure is open, else null. */
  installments: InstallmentsState | null;
  onToggleInstallments: () => void;
  onRepay: (amount: number) => Promise<string | null>;
  onRepayAll: () => Promise<string | null>;
  onShorten: () => void;
  /** Round 10: opens the extension dialog. */
  onExtend: () => void;
  onRecheck: () => void;
}

const STATUS_CLASS: Record<Loan["status"], string> = {
  PENDING_DISBURSEMENT: "pending",
  ACTIVE: "running",
  CLOSED: "done",
  DEFAULTED: "bad"
};

/** One loan: figures, status, installments on demand, and the repay / repay all / shorten actions. */
export function LoanCard({ loan, bankName, cash, waiting, slow, busy, installments, onToggleInstallments, onRepay, onRepayAll, onShorten, onExtend, onRecheck }: Props) {
  const id = useId();
  const [repayText, setRepayText] = useState("");
  const [confirmAll, setConfirmAll] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const remaining = remainingOf(loan);
  const weeksLeft = loan.weeksLeft ?? null;
  const open = isLoanOpen(loan.status);
  const locked = waiting || busy;
  const repayError = repaymentDraftError(repayText, remaining, cash);
  const repayAmount = Number(repayText);
  const extendBlocked = extendBlockedReason(loan, waiting);
  const repayPreview = repayError === null ? weeklyPaymentAfterRepayment(remaining, weeksLeft, repayAmount) : null;

  async function run(action: () => Promise<string | null>, onDone?: () => void) {
    setError(null);
    const message = await action();
    if (message) setError(message);
    else onDone?.();
  }

  function submitRepay(event: FormEvent) {
    event.preventDefault();
    if (repayError || locked) return;
    void run(() => onRepay(repayAmount), () => setRepayText(""));
  }

  return (
    <li className={`route-card loan-card${loan.status === "DEFAULTED" ? " loan-card--defaulted" : ""}`} data-testid={`loan-${loan.loanId}`}>
      <div className="route-card__head">
        <h3 className="route-card__name">
          {bankName} · {formatAmount(loan.principal)} cash
        </h3>
        <span className={`research-status research-status--${STATUS_CLASS[loan.status]}`}>{LOAN_STATUS_LABELS[loan.status]}</span>
      </div>
      <span className="loan-card__kind" data-testid="loan-kind">
        {LOAN_KIND_LABELS[loanKindOf(loan.kind)]}
      </span>
      {loan.forecast && (
        <p className="field__hint" data-testid="loan-forecast">
          {loanForecastText(loan.forecast)}
        </p>
      )}
      <dl className="route-card__facts">
        <div>
          <dt>Rate</dt>
          <dd>{formatRate(loan.annualRateBp)} a year</dd>
        </div>
        <div>
          <dt>Total</dt>
          <dd>{formatAmount(loan.total)} cash</dd>
        </div>
        <div>
          <dt>Still owed</dt>
          <dd>{remaining !== null ? `${formatAmount(remaining)} cash` : "–"}</dd>
        </div>
        <div>
          <dt>Weekly payment</dt>
          <dd>{formatAmount(loan.weeklyPayment)} cash</dd>
        </div>
        <div>
          <dt>Weeks left</dt>
          <dd>{weeksLeft !== null ? `${weeksLeft} of ${loan.termWeeks}` : `${loan.termWeeks} week term`}</dd>
        </div>
      </dl>
      {(loan.consecutiveMisses ?? 0) > 0 && loan.status === "ACTIVE" && (
        <p className="route-card__note route-card__note--bad">
          {loan.consecutiveMisses} installment{loan.consecutiveMisses === 1 ? "" : "s"} missed in a row. A third miss puts the loan in default.
        </p>
      )}

      {waiting &&
        (slow ? (
          <div className="route-card__note">
            <p>Still processing. The payment is taking longer than usual.</p>
            <button type="button" className="button button--secondary button--small" onClick={onRecheck}>
              Check again
            </button>
          </div>
        ) : (
          <p className="route-card__note" role="status">
            <span className="spinner" aria-hidden="true" /> {loan.status === "PENDING_DISBURSEMENT" ? "Paying the loan into your cash…" : "Taking the repayment from your cash…"}
          </p>
        ))}

      <button type="button" className="button button--secondary button--small" aria-expanded={installments !== null} aria-controls={`${id}-installments`} onClick={onToggleInstallments}>
        {installments ? "Hide installments" : "Show installments"}
      </button>
      {installments && (
        <div id={`${id}-installments`} className="loan-card__installments">
          {installments.status === "loading" && <p className="field__hint">Loading installments…</p>}
          {installments.status === "error" && <p className="network__error">The installments could not be loaded.</p>}
          {installments.status === "ready" &&
            (installments.installments.length === 0 ? (
              <p className="field__hint">No installment yet. The first is due one game week after the loan is paid out.</p>
            ) : (
              <table className="demand-table">
                <caption className="visually-hidden">Installments of the loan from {bankName}</caption>
                <thead>
                  <tr>
                    <th scope="col">Week</th>
                    <th scope="col">Amount</th>
                    <th scope="col">Penalty</th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {installments.installments.map((i) => (
                    <tr key={i.installment}>
                      <th scope="row">{i.installment}</th>
                      <td>{formatAmount(i.amount)}</td>
                      <td>{i.penalty ? formatAmount(i.penalty) : "–"}</td>
                      <td>{installmentStatusText(i.status)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ))}
        </div>
      )}

      {open && (
        <div className="loan-card__actions">
          <form className="loan-card__repay" onSubmit={submitRepay} noValidate>
            <div className="field">
              <label htmlFor={`${id}-repay`}>Repay part of the loan</label>
              <input
                id={`${id}-repay`}
                type="number"
                inputMode="numeric"
                min={1}
                max={remaining ?? undefined}
                step={1}
                value={repayText}
                disabled={locked}
                aria-invalid={repayText !== "" && repayError !== null}
                aria-describedby={`${id}-repay-hint`}
                onChange={(e) => setRepayText(e.target.value)}
              />
              <p id={`${id}-repay-hint`} className="field__hint">
                {repayText === ""
                  ? "Lowers the weekly payment."
                  : (repayError ?? (repayPreview !== null ? `New weekly payment: ${formatAmount(repayPreview)} cash.` : "Lowers the weekly payment."))}
              </p>
            </div>
            <button type="submit" className="button button--secondary button--small" disabled={repayError !== null || locked}>
              Repay
            </button>
          </form>
          <div className="route-card__actions">
            {confirmAll ? (
              <div className="route-card__confirm" role="group" aria-label="Confirm full repayment">
                <p>{remaining !== null ? `Pay ${formatAmount(remaining)} cash now and close the loan?` : "Pay everything still owed and close the loan?"}</p>
                <button
                  type="button"
                  className="button button--primary button--small"
                  disabled={locked}
                  onClick={() => {
                    setConfirmAll(false);
                    void run(onRepayAll);
                  }}
                >
                  Repay all
                </button>
                <button type="button" className="button button--secondary button--small" autoFocus onClick={() => setConfirmAll(false)}>
                  Cancel
                </button>
              </div>
            ) : (
              <button type="button" className="button button--secondary button--small" disabled={locked} onClick={() => setConfirmAll(true)}>
                Repay all{remaining !== null ? ` (${formatAmount(remaining)} cash)` : ""}
              </button>
            )}
            {loan.status === "ACTIVE" && (
              <button type="button" className="button button--secondary button--small" disabled={locked} onClick={onShorten}>
                Shorten the term
              </button>
            )}
            {loan.status === "ACTIVE" && (
              <button
                type="button"
                className="button button--secondary button--small"
                disabled={locked || extendBlocked !== null}
                title={extendBlocked ?? undefined}
                aria-describedby={extendBlocked ? `${id}-extend-blocked` : undefined}
                onClick={onExtend}
              >
                Extend the term
              </button>
            )}
            {loan.status === "ACTIVE" && extendBlocked && (
              <span id={`${id}-extend-blocked`} className="visually-hidden">
                {extendBlocked}
              </span>
            )}
          </div>
        </div>
      )}
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
    </li>
  );
}
