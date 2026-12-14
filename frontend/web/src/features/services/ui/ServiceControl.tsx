import { FormEvent, useEffect, useId, useState } from "react";
import { Link } from "react-router-dom";
import { useWakeAt } from "../../../shared/lib/useClock";
import { paths } from "../../../shared/routing/paths";
import { GameClockReading, gameNowAt, realTimeOf } from "../../operations/model/fares";
import { ServiceCatalogueEntry, ServiceState } from "../api/servicesApi";
import { cooldownText, currentChoice, effectText, isChangeable, isSettingLocked, pendingText, serviceLabel, settingEffect, settingLabel, SETTINGS } from "../model/rules";

interface Props {
  service: ServiceState;
  /** The catalogue entry, for the preview; null while the catalogue is not known. */
  entry: ServiceCatalogueEntry | null;
  /** Home's game clock, to end the cooldown in game time; null while unknown (the 409 decides). */
  gameClock: GameClockReading | null;
  /** A cooldown instant the server answered with (409), shown until the next read. */
  rejectedUntil: string | null;
  saving: boolean;
  /** The server's rejection in words, or null. */
  error: string | null;
  onApply: (setting: number) => void;
}

/**
 * One service: five settings −2..+2 as a radio group (keyboard: arrows, Space), each with the
 * preview of its effect; ±2 locked until researched, with a link to Research; today's and the pending
 * setting; the cooldown disabling the control. Apply sends the change (decision 5). Props only.
 */
export function ServiceControl({ service, entry, gameClock, rejectedUntil, saving, error, onApply }: Props) {
  const base = useId();
  const label = serviceLabel(service.serviceId);
  const choice = currentChoice(service);
  const [draft, setDraft] = useState<number>(choice);
  useEffect(() => setDraft(choice), [choice]);
  const pending = pendingText(service);
  const lockedUntil = service.changeableAt ?? rejectedUntil;
  // One re-render when game time reaches the end of the cooldown (no ticking, no reads).
  const realNow = useWakeAt(realTimeOf(gameClock, lockedUntil));
  const changeable = isChangeable(lockedUntil, gameNowAt(gameClock, realNow));
  const disabled = !changeable || saving;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (disabled || draft === choice || isSettingLocked(service, draft)) return;
    onApply(draft);
  }

  return (
    <form className="service" onSubmit={submit} noValidate aria-label={label} data-testid={`service-${service.serviceId}`}>
      <fieldset className="service__fieldset" disabled={disabled}>
        <legend className="service__name">{label}</legend>
        <p className="service__now" data-testid={`service-${service.serviceId}-today`}>
          Today: <strong>{settingLabel(service.setting)}</strong>
        </p>
        {pending && (
          <p className="service__pending" role="status" data-testid={`service-${service.serviceId}-pending`}>
            {pending}
          </p>
        )}
        <div className="service__options" role="radiogroup" aria-label={`${label} setting`}>
          {SETTINGS.map((s) => {
            const id = `${base}-${s}`;
            const locked = isSettingLocked(service, s);
            const preview = entry ? effectText(settingEffect(entry, s)) : null;
            return (
              <div key={s} className={`service__option${s === draft ? " service__option--chosen" : ""}${s === service.setting ? " service__option--today" : ""}${locked ? " service__option--locked" : ""}`}>
                <input
                  type="radio"
                  id={id}
                  name={`${base}-setting`}
                  value={s}
                  checked={s === draft}
                  disabled={locked}
                  aria-describedby={preview || locked ? `${id}-hint` : undefined}
                  onChange={() => setDraft(s)}
                />
                <label htmlFor={id} className="service__option-label">
                  {settingLabel(s)}
                </label>
                {(preview || locked) && (
                  <span id={`${id}-hint`} className="service__preview">
                    {locked ? "Locked. " : ""}
                    {preview}
                  </span>
                )}
                {locked && (
                  <Link to={paths.research} className="service__unlock">
                    Unlock in Research<span className="visually-hidden"> ({label} {settingLabel(s)})</span>
                  </Link>
                )}
              </div>
            );
          })}
        </div>
        <button type="submit" className="button button--primary button--small" disabled={disabled || draft === choice || isSettingLocked(service, draft)}>
          {saving ? "Saving…" : "Apply"}
        </button>
      </fieldset>
      {lockedUntil && !changeable && (
        <p className="route-card__note" role="status">
          {cooldownText(lockedUntil)}
        </p>
      )}
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
    </form>
  );
}
