import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Loan } from "../api/bankingApi";
import { extendedWeeklyPayment, extensionCharges, maxExtendWeeks, remainingOf } from "../model/loans";

interface Props {
  loan: Loan;
  /** The longest term of the loan's bank, or null when unknown. */
  longestTerm: number | null;
  /** Resolves to an error message, or null when done. */
  onConfirm: (weeks: number) => Promise<string | null>;
  onCancel: () => void;
}

/**
 * Extend a loan by whole weeks, up to the bank's longest term (brief B2). The rate keeps running on
 * the extra weeks: the preview shows the extra charges and the new weekly payment by the backend's
 * rule before confirming.
 */
export function ExtendForm({ loan, longestTerm, onConfirm, onCancel }: Props) {
  const id = useId();
  const weeksLeft = loan.weeksLeft ?? null;
  const max = maxExtendWeeks(weeksLeft, longestTerm);
  const [text, setText] = useState(max >= 1 ? "1" : "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const weeks = Number(text);
  const valid = text.trim() !== "" && Number.isInteger(weeks) && weeks >= 1 && weeks <= max;
  const remaining = remainingOf(loan);
  const extra = valid ? extensionCharges(remaining, loan.annualRateBp, weeks) : null;
  const payment = valid ? extendedWeeklyPayment(remaining, weeksLeft, loan.annualRateBp, weeks) : null;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!valid || busy) return;
    setBusy(true);
    setError(null);
    const message = await onConfirm(weeks);
    setBusy(false);
    if (message) setError(message);
  }

  if (weeksLeft === null || longestTerm === null || max < 1) {
    return (
      <div className="sell-form">
        <p>
          {weeksLeft === null || longestTerm === null
            ? "The weeks left on this loan or the bank's terms are not known yet."
            : `The loan already runs ${weeksLeft} weeks, the bank's longest term: it cannot be longer.`}
        </p>
        <div className="sell-form__actions">
          <button type="button" className="button button--secondary" onClick={onCancel}>
            Close
          </button>
        </div>
      </div>
    );
  }

  return (
    <form className="sell-form" onSubmit={submit} noValidate>
      <p>
        {weeksLeft} weeks left at {formatAmount(loan.weeklyPayment)} cash a week. Extending keeps the rate running on the extra weeks: the weekly payment usually falls, the total
        charges rise.
      </p>
      <div className="field">
        <label htmlFor={`${id}-weeks`}>Weeks to add</label>
        <input
          id={`${id}-weeks`}
          type="number"
          inputMode="numeric"
          min={1}
          max={max}
          step={1}
          value={text}
          aria-invalid={!valid}
          aria-describedby={`${id}-preview`}
          onChange={(e) => setText(e.target.value)}
        />
        <p id={`${id}-preview`} className="field__hint" aria-live="polite" data-testid="extend-preview">
          {valid && extra !== null && payment !== null
            ? `Extra charges: ${formatAmount(extra)} cash. New weekly payment: ${formatAmount(payment)} cash for ${weeksLeft + weeks} weeks.`
            : `Add 1 to ${max} week${max === 1 ? "" : "s"} (the bank's longest term is ${longestTerm} weeks).`}
        </p>
      </div>
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <div className="sell-form__actions">
        <button type="submit" className="button button--primary" disabled={!valid || busy}>
          {busy ? "Extending…" : "Extend the term"}
        </button>
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </form>
  );
}
