import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Loan } from "../api/bankingApi";
import { maxShortenWeeks, remainingOf, shortenedWeeklyPayment } from "../model/loans";

interface Props {
  loan: Loan;
  /** Resolves to an error message, or null when done. */
  onConfirm: (weeks: number) => Promise<string | null>;
  onCancel: () => void;
}

/** Shorten a loan by whole weeks, same rate; shows the new weekly payment by the backend's rule before confirming. */
export function ShortenForm({ loan, onConfirm, onCancel }: Props) {
  const id = useId();
  const weeksLeft = loan.weeksLeft ?? null;
  const max = maxShortenWeeks(weeksLeft);
  const [text, setText] = useState(max >= 1 ? "1" : "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const weeks = Number(text);
  const preview = shortenedWeeklyPayment(remainingOf(loan), weeksLeft, weeks);
  const valid = Number.isInteger(weeks) && weeks >= 1 && weeks <= max;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!valid || busy) return;
    setBusy(true);
    setError(null);
    const message = await onConfirm(weeks);
    setBusy(false);
    if (message) setError(message);
  }

  if (weeksLeft === null || max < 1) {
    return (
      <div className="sell-form">
        <p>{weeksLeft === null ? "The weeks left on this loan are not known yet." : "Only one week is left: the term cannot be shorter."}</p>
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
        {weeksLeft} weeks left at {formatAmount(loan.weeklyPayment)} cash a week. Shortening keeps the rate and raises the weekly payment.
      </p>
      <div className="field">
        <label htmlFor={`${id}-weeks`}>Weeks to remove</label>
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
        <p id={`${id}-preview`} className="field__hint" aria-live="polite" data-testid="shorten-preview">
          {valid && preview !== null
            ? `New weekly payment: ${formatAmount(preview)} cash for ${weeksLeft - weeks} week${weeksLeft - weeks === 1 ? "" : "s"}.`
            : `Remove 1 to ${max} week${max === 1 ? "" : "s"}.`}
        </p>
      </div>
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <div className="sell-form__actions">
        <button type="submit" className="button button--primary" disabled={!valid || busy}>
          {busy ? "Shortening…" : "Shorten the term"}
        </button>
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </form>
  );
}
