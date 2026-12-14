import { FormEvent, useEffect, useId, useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { useWakeAt } from "../../../shared/lib/useClock";
import { Characteristics, CHARACTERISTICS } from "../api/operationsApi";
import {
  bonusText,
  CHARACTERISTIC_LABELS,
  costEffectText,
  researchShare,
  servicesPartText,
  signedLevel,
  SPENDING_MAX,
  SPENDING_MIN,
  spendingCooldownText,
  spendingError,
  trainingPartText,
  VALUE_MAX,
  VALUE_TONE_LABELS,
  valueTone
} from "../model/characteristics";
import { faresChangeable, GameClockReading, gameNowAt, realTimeOf } from "../model/fares";

interface Props {
  characteristics: Characteristics;
  gameClock: GameClockReading | null;
  saving: boolean;
  /** The server's rejection in words, or null. */
  spendingError: string | null;
  /** A cooldown instant the server answered with (409), shown until the next read. */
  rejectedUntil: string | null;
  onSaveSpending: (level: number) => void;
}

/**
 * The six passenger characteristics: value (0..1000) with its colour band and the bonus in words,
 * the share from research points, and the spending level control with its cooldown in game time.
 * Props only.
 */
export function CharacteristicsPanel({ characteristics, gameClock, saving, spendingError: serverError, rejectedUntil, onSaveSpending }: Props) {
  const ids = { input: useId(), hint: useId(), error: useId() };
  const [draft, setDraft] = useState(String(characteristics.spendingLevel));
  useEffect(() => setDraft(String(characteristics.spendingLevel)), [characteristics.spendingLevel]);

  const lockedUntil = characteristics.spendingChangeableAt ?? rejectedUntil;
  // One re-render when game time reaches the end of the cooldown (no ticking, no reads).
  const realNow = useWakeAt(realTimeOf(gameClock, lockedUntil));
  const changeable = faresChangeable(lockedUntil, gameNowAt(gameClock, realNow));
  const draftError = spendingError(draft);
  const unchanged = draftError === null && Number(draft.trim()) === characteristics.spendingLevel;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (draftError || unchanged || !changeable) return;
    onSaveSpending(Number(draft.trim()));
  }

  return (
    <div className="characteristics">
      <ul className="characteristics__list">
        {CHARACTERISTICS.map((c) => {
          const value = characteristics.values[c];
          const tone = valueTone(value);
          const share = c === "SAFETY" ? null : researchShare(value, characteristics.researchPoints[c]);
          const servicesPart = servicesPartText(characteristics.services?.[c]);
          const trainingPart = trainingPartText(characteristics.training?.[c]);
          return (
            <li key={c} className={`characteristic characteristic--${tone}`} data-testid={`characteristic-${c}`} data-tone={tone}>
              <div className="characteristic__head">
                <span className="characteristic__name">{CHARACTERISTIC_LABELS[c]}</span>
                <span className="characteristic__value">
                  {Math.round(value)}
                  <span className="visually-hidden"> of {VALUE_MAX}, {VALUE_TONE_LABELS[tone]}</span>
                </span>
              </div>
              <span className="characteristic__track" aria-hidden="true">
                <span className="characteristic__fill" style={{ width: `${(value / VALUE_MAX) * 100}%` }} />
                {share && share.points > 0 && <span className="characteristic__research" style={{ width: `${(share.points / VALUE_MAX) * 100}%` }} />}
              </span>
              <p className="characteristic__bonus">{bonusText(c, characteristics.bonuses)}</p>
              {share && <p className="characteristic__share">{share.text}</p>}
              {servicesPart && (
                <p className="characteristic__services" data-testid={`characteristic-${c}-services`}>
                  {servicesPart}
                </p>
              )}
              {trainingPart && (
                <p className="characteristic__training" data-testid={`characteristic-${c}-training`}>
                  {trainingPart}
                </p>
              )}
            </li>
          );
        })}
      </ul>
      <p className="field__hint">
        Research points come from completed bonus research; allocate them on <Link to={paths.standing}>Standing</Link>. Points from services are set on{" "}
        <Link to={paths.services}>Services</Link>; points from training on <Link to={paths.staff}>Staff</Link>.
      </p>

      <form className="spending" onSubmit={submit} noValidate>
        <div className="field">
          <label htmlFor={ids.input}>Spending level</label>
          <input
            id={ids.input}
            type="number"
            inputMode="numeric"
            min={SPENDING_MIN}
            max={SPENDING_MAX}
            step={1}
            value={draft}
            disabled={!changeable || saving}
            aria-invalid={draftError !== null}
            aria-describedby={draftError ? `${ids.hint} ${ids.error}` : ids.hint}
            onChange={(e) => setDraft(e.target.value)}
          />
          <p id={ids.hint} className="field__hint">
            −500 to +500; now {signedLevel(characteristics.spendingLevel)} ({costEffectText(characteristics.bonuses.costPercent)}). Higher spending raises comfort and reliability and costs more. A change applies from the next game day.
          </p>
          {draftError && (
            <p id={ids.error} className="field__error">
              {draftError}
            </p>
          )}
        </div>
        <button type="submit" className="button button--primary" disabled={!changeable || saving || draftError !== null || unchanged}>
          {saving ? "Saving…" : "Apply spending level"}
        </button>
      </form>
      {lockedUntil && !changeable && (
        <p className="route-card__note" role="status">
          {spendingCooldownText(lockedUntil)}
        </p>
      )}
      {serverError && (
        <p className="network__error" role="alert">
          {serverError}
        </p>
      )}
    </div>
  );
}
