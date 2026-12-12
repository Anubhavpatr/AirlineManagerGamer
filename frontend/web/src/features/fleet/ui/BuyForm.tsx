import { FormEvent, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { AircraftModel, CabinLayout, FLEET_ERRORS } from "../api/fleetApi";
import { cabinProblem, defaultCabin } from "../model/cabinRules";
import { errorMessage, lockedModelText } from "../model/messages";
import { BuyResult } from "../model/useFleet";
import { CabinSliders } from "./CabinSliders";

interface Props {
  model: AircraftModel;
  onSubmit: (cabin: CabinLayout) => Promise<BuyResult>;
  onCancel: () => void;
  /** The research that unlocks the model, by name, for the server's `fleet.model_locked` (round 8). */
  lockedResearchName?: string | null;
}

/** Seats for a new aircraft, then the order. The price is the server's; it is paid through the wallet. */
export function BuyForm({ model, onSubmit, onCancel, lockedResearchName = null }: Props) {
  const [cabin, setCabin] = useState<CabinLayout>(() => defaultCabin(model));
  const [sending, setSending] = useState(false);
  const [cabinError, setCabinError] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const problem = cabinProblem(cabin, model);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (problem || sending) return;
    setSending(true);
    setCabinError(null);
    setFormError(null);
    const result = await onSubmit(cabin);
    if (result.ok) return; // the page closes the form
    setSending(false);
    if (result.error.code === FLEET_ERRORS.invalidCabin) setCabinError(errorMessage(result.error));
    else if (result.error.code === FLEET_ERRORS.modelLocked) setFormError(lockedModelText(lockedResearchName));
    else setFormError(errorMessage(result.error));
  }

  return (
    <form className="buy-form" onSubmit={submit} noValidate>
      <p className="buy-form__summary">
        {model.maker} {model.name} · {formatAmount(model.rangeKm)} km range · <strong>{formatAmount(model.price)} cash</strong>
      </p>
      <CabinSliders
        limits={model}
        value={cabin}
        disabled={sending}
        serverError={cabinError}
        onChange={(next) => {
          setCabin(next);
          setCabinError(null);
        }}
      />
      {formError && (
        <p className="network__error" role="alert">
          {formError}
        </p>
      )}
      <p className="field__hint">The price is taken from your cash once the order is confirmed. The aircraft arrives as soon as it is paid.</p>
      <div className="profile__actions">
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className="button button--primary" disabled={problem !== null || sending}>
          {sending ? "Ordering…" : `Buy for ${formatAmount(model.price)} cash`}
        </button>
      </div>
    </form>
  );
}
