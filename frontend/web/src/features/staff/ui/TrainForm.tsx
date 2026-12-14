import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Dialog } from "../../../shared/ui/Dialog";
import { StaffLevels, StaffWages, TRAINING_AREAS, TRAINING_STEPS, TrainingArea, TrainingRequest, TrainingStep } from "../api/staffApi";
import { AREA_LABELS, eligibleWorkers, MAX_TRAINING_WORKERS, STEP_LABELS, stepText, trainDraftError, trainingCostOf } from "../model/training";
import { parseWorkers } from "../model/workforce";

interface Props {
  levels: StaffLevels | null;
  wages: StaffWages | null;
  /** A training is in flight or waits for the wallet: the form is locked. */
  busy: boolean;
  /** Resolves to an error message, or null when the training was accepted. */
  onTrain: (request: TrainingRequest) => Promise<string | null>;
}

/**
 * Train staff (brief T-c): area, step and workers 1..eligible, the cost preview (`workers ×
 * trainingCost[step]`), a confirm dialog before anything is paid.
 */
export function TrainForm({ levels, wages, busy, onTrain }: Props) {
  const id = useId();
  const [area, setArea] = useState<TrainingArea>("GROUND");
  const [step, setStep] = useState<TrainingStep>("ENTRY");
  const [text, setText] = useState("1");
  const [confirming, setConfirming] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const eligible = eligibleWorkers(levels, area, step);
  const draftError = trainDraftError(text, eligible, area, step, busy);
  const workers = parseWorkers(text) ?? 0;
  const cost = draftError === null ? trainingCostOf(workers, step, wages) : null;
  const perWorker = wages?.trainingCost?.[step] ?? null;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (draftError !== null) return;
    setError(null);
    setConfirming(true);
  }

  async function confirm() {
    setConfirming(false);
    const message = await onTrain({ area, step, workers });
    if (message) setError(message);
  }

  const hint =
    draftError ??
    [
      cost !== null ? `Cost: ${formatAmount(cost)} cash${perWorker !== null ? ` (${formatAmount(perWorker)} per worker)` : ""}.` : "The cost is shown once the training costs are known.",
      eligible !== null ? `${formatAmount(eligible)} eligible.` : null
    ]
      .filter(Boolean)
      .join(" ");

  return (
    <>
      <form className="staff-form" onSubmit={submit} noValidate aria-label="Train staff">
        <div className="loan-form__inputs">
          <div className="field">
            <label htmlFor={`${id}-area`}>Area</label>
            <select id={`${id}-area`} className="select" value={area} onChange={(e) => setArea(e.target.value as TrainingArea)}>
              {TRAINING_AREAS.map((a) => (
                <option key={a} value={a}>
                  {AREA_LABELS[a]}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor={`${id}-step`}>Training</label>
            <select id={`${id}-step`} className="select" value={step} onChange={(e) => setStep(e.target.value as TrainingStep)}>
              {TRAINING_STEPS.map((s) => (
                <option key={s} value={s}>
                  {STEP_LABELS[s]}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor={`${id}-workers`}>Workers to train</label>
            <input
              id={`${id}-workers`}
              type="number"
              inputMode="numeric"
              min={1}
              max={Math.max(1, Math.min(eligible ?? 1, MAX_TRAINING_WORKERS))}
              step={1}
              value={text}
              aria-invalid={text !== "" && draftError !== null && !busy}
              aria-describedby={`${id}-hint`}
              onChange={(e) => setText(e.target.value)}
            />
          </div>
        </div>
        <p id={`${id}-hint`} className="field__hint" aria-live="polite" data-testid="train-hint">
          {hint}
        </p>
        {error && (
          <p className="network__error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" className="button button--primary button--small" disabled={draftError !== null}>
          Train…
        </button>
      </form>
      {confirming && (
        <Dialog title="Train staff" onClose={() => setConfirming(false)}>
          <div className="sell-form">
            <p>
              Train {formatAmount(workers)} worker{workers === 1 ? "" : "s"} {stepText(step, area)}
              {cost !== null ? ` for ${formatAmount(cost)} cash` : ""}? The cash is taken from your wallet once.
            </p>
            <div className="sell-form__actions">
              <button type="button" className="button button--primary" onClick={() => void confirm()}>
                Confirm training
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
