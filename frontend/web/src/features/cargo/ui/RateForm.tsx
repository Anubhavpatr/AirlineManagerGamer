import { FormEvent, useEffect, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { useWakeAt } from "../../../shared/lib/useClock";
import { fareBounds, GameClockReading, gameNowAt, realTimeOf } from "../../operations/model/fares";
import { cooldownText, isChangeable } from "../../services/model/rules";
import { CargoOverview, CargoRoute } from "../api/cargoApi";
import { cargoPreview, previewLimitText, rateError } from "../model/rules";

interface Props {
  route: CargoRoute;
  characteristics: CargoOverview["characteristics"];
  /** Home's game clock, to end the cooldown in game time; null while unknown (the 409 decides). */
  gameClock: GameClockReading | null;
  /** A cooldown instant the server answered with (409), shown until the next read. */
  rejectedUntil: string | null;
  saving: boolean;
  /** The server's rejection in words, or null. */
  error: string | null;
  onSave: (rate: number) => void;
}

/**
 * The rate of one route: a whole amount between half and twice the reference rate, once per game day,
 * with the demand, the tonnes and the revenue it would bring (C-b). Props only.
 */
export function RateForm({ route, characteristics, gameClock, rejectedUntil, saving, error, onSave }: Props) {
  const id = useId();
  const current = route.nextRate ?? route.rate;
  const [text, setText] = useState(String(current));
  useEffect(() => setText(String(current)), [current]);
  const { min, max } = fareBounds(route.referenceRate);
  const problem = rateError(text, route.referenceRate);
  const rate = problem === null ? Number(text) : null;
  const preview = rate === null ? null : cargoPreview({ ...route, rate, characteristics });
  const lockedUntil = route.rateChangeableAt ?? rejectedUntil;
  // One re-render when game time reaches the end of the cooldown (no ticking, no reads).
  const realNow = useWakeAt(realTimeOf(gameClock, lockedUntil));
  const changeable = isChangeable(lockedUntil, gameNowAt(gameClock, realNow));
  const canSave = rate !== null && rate !== current && changeable && !saving;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (canSave) onSave(rate);
  }

  return (
    <form className="staff-form" onSubmit={submit} noValidate aria-label={`Cargo rate ${route.from} to ${route.to}`}>
      <div className="field">
        <label htmlFor={`${id}-rate`}>Rate, cash per tonne</label>
        <input
          id={`${id}-rate`}
          type="number"
          inputMode="numeric"
          min={min}
          max={max}
          step={1}
          value={text}
          disabled={!changeable || saving}
          aria-invalid={problem !== null}
          aria-describedby={problem ? `${id}-hint ${id}-error` : `${id}-hint`}
          onChange={(e) => setText(e.target.value)}
        />
        <p id={`${id}-hint`} className="field__hint">
          {formatAmount(min)} to {formatAmount(max)}; the reference rate is {formatAmount(route.referenceRate)}. Applies from the next game day.
        </p>
        {problem && (
          <p id={`${id}-error`} className="field__error">
            {problem}
          </p>
        )}
      </div>
      {preview && (
        <div aria-live="polite" data-testid={`cargo-preview-${route.routeId}`}>
          <dl className="route-card__facts">
            <div>
              <dt>Demand at this rate</dt>
              <dd>{formatAmount(preview.demandCaptured)} t each way</dd>
            </div>
            <div>
              <dt>Carried, both ways</dt>
              <dd>{formatAmount(preview.tonnes)} t</dd>
            </div>
            <div>
              <dt>Revenue before costs</dt>
              <dd>{formatAmount(preview.revenue)} cash</dd>
            </div>
          </dl>
          <p className="field__hint">{previewLimitText(preview, route.capacityPerDay)} Estimated with today's characteristics and flights.</p>
        </div>
      )}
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
      <button type="submit" className="button button--primary button--small" disabled={!canSave}>
        {saving ? "Saving…" : "Set rate"}
      </button>
    </form>
  );
}
