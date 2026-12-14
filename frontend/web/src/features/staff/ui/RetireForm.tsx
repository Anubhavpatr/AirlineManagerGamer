import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { StaffWages } from "../api/staffApi";
import { parseWorkers, retireDraftError } from "../model/workforce";

interface Props {
  idleWorkers: number;
  wages: StaffWages | null;
  busy: boolean;
  /** Resolves to an error message, or null when done. */
  onRetire: (workers: number) => Promise<string | null>;
}

/** Retire idle permanent staff (1..idle), free and immediate; disabled with a reason at 0 idle. */
export function RetireForm({ idleWorkers, wages, busy, onRetire }: Props) {
  const id = useId();
  const [text, setText] = useState(idleWorkers >= 1 ? "1" : "");
  const [error, setError] = useState<string | null>(null);
  const draftError = retireDraftError(text, idleWorkers);
  const workers = parseWorkers(text) ?? 0;
  const none = idleWorkers < 1;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (draftError !== null || busy) return;
    setError(null);
    const message = await onRetire(workers);
    if (message) setError(message);
    else setText("1");
  }

  const hint = draftError ?? (wages ? `Saves ${formatAmount(workers * wages.permanentPerDay)} cash per game day. Retiring is free.` : "Retiring is free.");

  return (
    <form className="staff-form" onSubmit={submit} noValidate aria-label="Retire idle staff">
      <div className="field">
        <label htmlFor={`${id}-workers`}>Idle workers to retire</label>
        <input
          id={`${id}-workers`}
          type="number"
          inputMode="numeric"
          min={1}
          max={Math.max(idleWorkers, 1)}
          step={1}
          value={text}
          disabled={none || busy}
          aria-invalid={!none && text !== "" && draftError !== null}
          aria-describedby={`${id}-hint`}
          onChange={(e) => setText(e.target.value)}
        />
        <p id={`${id}-hint`} className="field__hint" aria-live="polite" data-testid="retire-hint">
          {hint}
        </p>
      </div>
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <button type="submit" className="button button--secondary button--small" disabled={draftError !== null || busy}>
        {busy ? "Retiring…" : "Retire"}
      </button>
    </form>
  );
}
