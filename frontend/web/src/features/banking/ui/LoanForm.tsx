import { FormEvent, useEffect, useId, useRef, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Bank, LoanRequest } from "../api/bankingApi";
import { loanDraftError, MIN_PRINCIPAL, parseAmount } from "../model/loans";
import { errorMessage } from "../model/messages";
import { formatRate } from "../model/rates";
import { QuoteState } from "../model/useLoanQuote";

interface Props {
  bank: Bank;
  defaulted: boolean;
  quote: QuoteState;
  taking: boolean;
  /** The draft as it stands, valid or not (the page asks for the quote). */
  onDraftChange: (request: LoanRequest | null) => void;
  /** Resolves to an error message, or null when accepted. */
  onSubmit: (request: LoanRequest) => Promise<string | null>;
}

/** Principal and term at one bank, with the live quote (charges, total, weekly payment). */
export function LoanForm({ bank, defaulted, quote, taking, onDraftChange, onSubmit }: Props) {
  const id = useId();
  const [principal, setPrincipal] = useState("");
  const [term, setTerm] = useState<number | null>(bank.termsWeeks[0] ?? null);
  const [error, setError] = useState<string | null>(null);
  const draftError = loanDraftError(principal, term, bank, defaulted);
  const amount = parseAmount(principal);
  const request = draftError === null && amount !== null && term !== null ? { bankId: bank.bankId, principal: amount, termWeeks: term } : null;
  const requestKey = request ? `${request.bankId}:${request.principal}:${request.termWeeks}` : null;

  const latest = useRef(request);
  latest.current = request;
  // Told once per distinct draft (the key stands for the request).
  useEffect(() => onDraftChange(latest.current), [requestKey, onDraftChange]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!request || taking) return;
    setError(null);
    const message = await onSubmit(request);
    if (message) setError(message);
    else setPrincipal("");
  }

  return (
    <form className="loan-form" onSubmit={submit} noValidate aria-label={`Loan from ${bank.name}`}>
      <div className="loan-form__inputs">
        <div className="field">
          <label htmlFor={`${id}-principal`}>Amount to borrow</label>
          <input
            id={`${id}-principal`}
            type="number"
            inputMode="numeric"
            min={MIN_PRINCIPAL}
            max={bank.availableToBorrow}
            step={1}
            value={principal}
            disabled={defaulted}
            aria-invalid={principal !== "" && draftError !== null}
            aria-describedby={`${id}-principal-hint`}
            onChange={(e) => setPrincipal(e.target.value)}
          />
          <p id={`${id}-principal-hint`} className="field__hint">
            {principal !== "" && draftError ? draftError : `${formatAmount(MIN_PRINCIPAL)} to ${formatAmount(bank.availableToBorrow)} cash.`}
          </p>
        </div>
        <div className="field">
          <label htmlFor={`${id}-term`}>Term</label>
          <select id={`${id}-term`} className="select" value={term ?? ""} disabled={defaulted} onChange={(e) => setTerm(Number(e.target.value))}>
            {bank.termsWeeks.map((w) => (
              <option key={w} value={w}>
                {w} weeks
              </option>
            ))}
          </select>
          <p className="field__hint">A longer term raises the rate.</p>
        </div>
      </div>

      <div className="loan-quote" aria-live="polite" data-testid="loan-quote">
        {quote.status === "idle" && <p className="field__hint">Enter an amount to see the cost of the loan.</p>}
        {quote.status === "loading" && <p className="field__hint">Quoting…</p>}
        {quote.status === "error" && <p className="network__error">{errorMessage(quote.error)}</p>}
        {quote.status === "ready" && (
          <dl className="route-card__facts">
            <div>
              <dt>Rate</dt>
              <dd>{formatRate(quote.quote.annualRateBp)} a year</dd>
            </div>
            <div>
              <dt>Charges</dt>
              <dd>{formatAmount(quote.quote.charges)} cash</dd>
            </div>
            <div>
              <dt>Total to repay</dt>
              <dd>{formatAmount(quote.quote.total)} cash</dd>
            </div>
            <div>
              <dt>Weekly payment</dt>
              <dd>{formatAmount(quote.quote.weeklyPayment)} cash</dd>
            </div>
          </dl>
        )}
      </div>

      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <button type="submit" className="button button--primary button--small" disabled={request === null || taking}>
        {taking ? "Requesting…" : amount !== null && request ? `Borrow ${formatAmount(amount)} cash` : "Borrow"}
      </button>
    </form>
  );
}
