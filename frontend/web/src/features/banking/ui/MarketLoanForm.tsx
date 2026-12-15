import { FormEvent, useEffect, useId, useRef, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Bank, CreditRating, LoanRequest, MarketLoanRequest } from "../api/bankingApi";
import { MIN_PRINCIPAL, parseAmount } from "../model/loans";
import { errorMessage } from "../model/messages";
import { capacityLeft, marketLoanDraftError, parseForecast } from "../model/rating";
import { formatRate } from "../model/rates";
import { MarketQuoteState } from "../model/useMarketQuote";

interface Props {
  /** The unlocked banks. */
  banks: Bank[];
  rating: CreditRating | null;
  defaulted: boolean;
  /** The structural-profit estimate of the judging day (`today + 8`), the forecast's prefill; null when unknown. */
  estimate: number | null;
  quote: MarketQuoteState;
  taking: boolean;
  /** The draft as it stands (the page asks for the quote); null while it is invalid. */
  onDraftChange: (request: LoanRequest | null) => void;
  /** Resolves to an error message, or null when accepted. */
  onSubmit: (request: MarketLoanRequest) => Promise<string | null>;
}

const signedBp = (bp: number) => (bp > 0 ? `+${formatRate(bp)}` : bp < 0 ? `−${formatRate(-bp)}` : "no change");

/**
 * A financial-markets loan (round 12, brief M-b): bank, principal, term and the player's forecast of
 * the structural profit eight game days ahead, prefilled with the forecast's estimate for that day
 * (until the player edits it), with the live market quote (rate with the rating's adjustment).
 */
export function MarketLoanForm({ banks, rating, defaulted, estimate, quote, taking, onDraftChange, onSubmit }: Props) {
  const id = useId();
  const [bankId, setBankId] = useState(banks[0]?.bankId ?? "");
  const bank = banks.find((b) => b.bankId === bankId) ?? banks[0] ?? null;
  const [principal, setPrincipal] = useState("");
  const [term, setTerm] = useState<number | null>(bank?.termsWeeks[0] ?? null);
  /** Null while the player has not typed a forecast: the field shows the estimate. */
  const [forecastTyped, setForecastTyped] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const forecastText = forecastTyped ?? (estimate !== null ? String(estimate) : "");
  const left = rating ? capacityLeft(rating) : null;
  const draftError = marketLoanDraftError(principal, term, bank, forecastText, { defaulted, forecastPending: rating?.pending != null, capacityLeft: left });
  const amount = parseAmount(principal);
  const forecast = parseForecast(forecastText);
  const request: MarketLoanRequest | null =
    draftError === null && bank && amount !== null && term !== null && forecast !== null ? { bankId: bank.bankId, principal: amount, termWeeks: term, forecast } : null;
  // The quote does not depend on the forecast: it is asked for once bank, amount and term are valid.
  const quoteRequest: LoanRequest | null =
    bank && amount !== null && amount >= MIN_PRINCIPAL && term !== null && bank.termsWeeks.includes(term) && !defaulted ? { bankId: bank.bankId, principal: amount, termWeeks: term } : null;
  const quoteKey = quoteRequest ? `${quoteRequest.bankId}:${quoteRequest.principal}:${quoteRequest.termWeeks}` : null;

  const latest = useRef(quoteRequest);
  latest.current = quoteRequest;
  useEffect(() => onDraftChange(latest.current), [quoteKey, onDraftChange]);

  function changeBank(next: string) {
    setBankId(next);
    const nextBank = banks.find((b) => b.bankId === next);
    setTerm(nextBank?.termsWeeks[0] ?? null);
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!request || taking) return;
    setError(null);
    const message = await onSubmit(request);
    if (message) setError(message);
    else {
      setPrincipal("");
      setForecastTyped(null);
    }
  }

  const principalHint = left !== null ? `${formatAmount(MIN_PRINCIPAL)} to ${formatAmount(left)} cash (your market capacity left).` : `At least ${formatAmount(MIN_PRINCIPAL)} cash.`;

  return (
    <form className="loan-form" onSubmit={submit} noValidate aria-label="Market loan">
      <div className="loan-form__inputs">
        <div className="field">
          <label htmlFor={`${id}-bank`}>Bank</label>
          <select id={`${id}-bank`} className="select" value={bank?.bankId ?? ""} disabled={defaulted || banks.length === 0} onChange={(e) => changeBank(e.target.value)}>
            {banks.map((b) => (
              <option key={b.bankId} value={b.bankId}>
                {b.name}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-principal`}>Amount to borrow</label>
          <input
            id={`${id}-principal`}
            type="number"
            inputMode="numeric"
            min={MIN_PRINCIPAL}
            max={left ?? undefined}
            step={1}
            value={principal}
            disabled={defaulted}
            aria-invalid={principal !== "" && draftError !== null}
            aria-describedby={`${id}-principal-hint`}
            onChange={(e) => setPrincipal(e.target.value)}
          />
          <p id={`${id}-principal-hint`} className="field__hint">
            {principalHint}
          </p>
        </div>
        <div className="field">
          <label htmlFor={`${id}-term`}>Term</label>
          <select id={`${id}-term`} className="select" value={term ?? ""} disabled={defaulted || !bank} onChange={(e) => setTerm(Number(e.target.value))}>
            {(bank?.termsWeeks ?? []).map((w) => (
              <option key={w} value={w}>
                {w} weeks
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-forecast`}>Your structural profit forecast, 8 game days ahead</label>
          <input
            id={`${id}-forecast`}
            type="text"
            inputMode="numeric"
            value={forecastText}
            disabled={defaulted}
            aria-invalid={forecastText !== "" && parseForecast(forecastText) === null}
            aria-describedby={`${id}-forecast-hint`}
            onChange={(e) => setForecastTyped(e.target.value)}
          />
          <p id={`${id}-forecast-hint`} className="field__hint" data-testid="forecast-hint">
            {estimate !== null ? `Our estimate: ${formatAmount(estimate)} cash. ` : "No estimate yet. "}A profit above your forecast is not rewarded; a shortfall lowers your rating.
          </p>
        </div>
      </div>

      <div className="loan-quote" aria-live="polite" data-testid="market-quote">
        {quote.status === "idle" && <p className="field__hint">Enter an amount to see the cost of the market loan.</p>}
        {quote.status === "loading" && <p className="field__hint">Quoting…</p>}
        {quote.status === "error" && <p className="network__error">{errorMessage(quote.error)}</p>}
        {quote.status === "ready" && (
          <dl className="route-card__facts">
            <div>
              <dt>Rate</dt>
              <dd>
                {formatRate(quote.quote.annualRateBp)} a year ({quote.quote.rating}: {signedBp(quote.quote.ratingAdjustmentBp)})
              </dd>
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
            <div>
              <dt>Judged on</dt>
              <dd>{quote.quote.forecastGameDay}</dd>
            </div>
          </dl>
        )}
      </div>

      {draftError && (principal !== "" || defaulted || rating?.pending) && (
        <p className="field__hint" data-testid="market-draft-error">
          {draftError}
        </p>
      )}
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <button type="submit" className="button button--primary button--small" disabled={request === null || taking}>
        {taking ? "Requesting…" : request ? `Borrow ${formatAmount(request.principal)} cash on the markets` : "Borrow on the markets"}
      </button>
    </form>
  );
}
