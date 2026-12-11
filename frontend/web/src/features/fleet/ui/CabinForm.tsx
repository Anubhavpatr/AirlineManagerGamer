import { FormEvent, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { Aircraft, CabinLayout, FLEET_ERRORS } from "../api/fleetApi";
import { CabinLimits, cabinProblem } from "../model/cabinRules";
import { errorMessage } from "../model/messages";
import { CabinSliders } from "./CabinSliders";

interface Props {
  aircraft: Aircraft;
  limits: CabinLimits;
  /** Resolves to the server's rejection, or null on success (the page closes the form). */
  onSubmit: (cabin: CabinLayout) => Promise<ApiError | null>;
  onCancel: () => void;
}

/** Changes the seats of an unassigned aircraft. */
export function CabinForm({ aircraft, limits, onSubmit, onCancel }: Props) {
  const [cabin, setCabin] = useState<CabinLayout>({ economy: aircraft.economy, business: aircraft.business, first: aircraft.first });
  const [sending, setSending] = useState(false);
  const [cabinError, setCabinError] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const unchanged = cabin.economy === aircraft.economy && cabin.business === aircraft.business && cabin.first === aircraft.first;
  const problem = cabinProblem(cabin, limits);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (problem || unchanged || sending) return;
    setSending(true);
    setCabinError(null);
    setFormError(null);
    const error = await onSubmit(cabin);
    if (!error) return;
    setSending(false);
    if (error.code === FLEET_ERRORS.invalidCabin) setCabinError(errorMessage(error));
    else setFormError(errorMessage(error));
  }

  return (
    <form className="buy-form" onSubmit={submit} noValidate>
      <CabinSliders
        limits={limits}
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
      <div className="profile__actions">
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className="button button--primary" disabled={problem !== null || unchanged || sending}>
          {sending ? "Saving…" : "Save cabin"}
        </button>
      </div>
    </form>
  );
}
