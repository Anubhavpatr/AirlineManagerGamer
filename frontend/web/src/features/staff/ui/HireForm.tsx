import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Dialog } from "../../../shared/ui/Dialog";
import { StaffWages } from "../api/staffApi";
import { hireDraftError, hiringCostOf, parseWorkers, savedPerDayIfAllPermanent } from "../model/workforce";

interface Props {
  agencyWorkers: number;
  wages: StaffWages | null;
  /** A hiring is in flight or waits for the wallet: the form is locked. */
  busy: boolean;
  /** Resolves to an error message, or null when the hiring was accepted. */
  onHire: (workers: number) => Promise<string | null>;
}

/**
 * Hire agency workers permanently: one value set by a number field or a slider (1..agency), the
 * one-off cost and the daily saving shown, a confirm dialog before anything is paid.
 */
export function HireForm({ agencyWorkers, wages, busy, onHire }: Props) {
  const id = useId();
  const [text, setText] = useState(agencyWorkers >= 1 ? "1" : "");
  const [confirming, setConfirming] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const draftError = hireDraftError(text, agencyWorkers, busy);
  const workers = parseWorkers(text) ?? 0;
  const cost = draftError === null ? hiringCostOf(workers, wages) : null;
  const saving = draftError === null ? savedPerDayIfAllPermanent(workers, wages) : null;
  const sliderValue = Math.min(Math.max(workers, 1), Math.max(agencyWorkers, 1));

  function submit(event: FormEvent) {
    event.preventDefault();
    if (draftError !== null) return;
    setError(null);
    setConfirming(true);
  }

  async function confirm() {
    setConfirming(false);
    const message = await onHire(workers);
    if (message) setError(message);
  }

  const hint =
    draftError ??
    [cost !== null ? `One-off cost: ${formatAmount(cost)} cash.` : "The cost is shown once the wages are known.", saving !== null ? `Saves ${formatAmount(saving)} cash per game day.` : null]
      .filter(Boolean)
      .join(" ");

  return (
    <>
      <form className="staff-form" onSubmit={submit} noValidate aria-label="Hire agency workers">
        <div className="field">
          <label htmlFor={`${id}-workers`}>Agency workers to hire permanently</label>
          <div className="staff-form__inputs">
            <input
              id={`${id}-workers`}
              type="number"
              inputMode="numeric"
              min={1}
              max={Math.max(agencyWorkers, 1)}
              step={1}
              value={text}
              disabled={agencyWorkers < 1}
              aria-invalid={text !== "" && draftError !== null && !busy}
              aria-describedby={`${id}-hint`}
              onChange={(e) => setText(e.target.value)}
            />
            <input
              type="range"
              className="staff-form__slider"
              aria-label="Agency workers to hire, slider"
              min={1}
              max={Math.max(agencyWorkers, 1)}
              step={1}
              value={sliderValue}
              disabled={agencyWorkers < 1}
              aria-valuetext={`${sliderValue} of ${agencyWorkers} agency workers`}
              onChange={(e) => setText(e.target.value)}
            />
          </div>
          <p id={`${id}-hint`} className="field__hint" aria-live="polite" data-testid="hire-hint">
            {hint}
          </p>
        </div>
        {error && (
          <p className="network__error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" className="button button--primary button--small" disabled={draftError !== null}>
          Hire…
        </button>
      </form>
      {confirming && (
        <Dialog title="Hire agency workers permanently" onClose={() => setConfirming(false)}>
          <div className="sell-form">
            <p>
              Hire {formatAmount(workers)} agency worker{workers === 1 ? "" : "s"} as permanent staff
              {cost !== null ? ` for ${formatAmount(cost)} cash` : ""}? The cash is taken from your wallet once.
            </p>
            <div className="sell-form__actions">
              <button type="button" className="button button--primary" onClick={() => void confirm()}>
                Confirm hiring
              </button>
              <button type="button" className="button button--secondary" onClick={() => setConfirming(false)}>
                Cancel
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  );
}
