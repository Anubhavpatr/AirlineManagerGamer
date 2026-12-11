import { useId } from "react";
import { CabinLayout } from "../api/fleetApi";
import { CABIN_CLASSES, CabinClass, CabinLimits, cabinProblem, classCap, fillWithEconomy, maxSeats, SEAT_UNITS, totalSeats, unitsLeft, unitsUsed, withSeats } from "../model/cabinRules";

interface Props {
  limits: CabinLimits;
  value: CabinLayout;
  onChange: (cabin: CabinLayout) => void;
  disabled?: boolean;
  /** A server rejection of the cabin, in plain words; shown under the sliders. */
  serverError?: string | null;
}

const LABELS: Record<CabinClass, string> = { economy: "Economy", business: "Business", first: "First" };

/**
 * Seats per class. Each slider keeps the model's own scale, and a change is clamped so the layout
 * always obeys the cabin rule (space, class caps); the space left is shown as text and as a meter.
 */
export function CabinSliders({ limits, value, onChange, disabled = false, serverError = null }: Props) {
  const id = useId();
  const used = unitsUsed(value);
  const left = unitsLeft(value, limits);
  const problem = cabinProblem(value, limits);
  const summaryId = `${id}-summary`;
  const errorId = `${id}-error`;
  const message = problem ?? serverError;

  return (
    <fieldset className="cabin" disabled={disabled} aria-describedby={message ? `${summaryId} ${errorId}` : summaryId}>
      <legend className="cabin__legend">Cabin layout</legend>
      {CABIN_CLASSES.map((cls) => {
        const inputId = `${id}-${cls}`;
        const hintId = `${inputId}-hint`;
        const cap = classCap(cls, limits);
        const room = maxSeats(cls, value, limits);
        return (
          <div key={cls} className="cabin__row">
            <label htmlFor={inputId} className="cabin__label">
              {LABELS[cls]} seats
            </label>
            <input
              id={inputId}
              type="range"
              min={0}
              max={cap}
              step={1}
              value={value[cls]}
              disabled={cap === 0}
              aria-describedby={hintId}
              aria-valuetext={`${value[cls]} ${LABELS[cls]} seats`}
              onChange={(e) => onChange(withSeats(value, cls, Number(e.target.value), limits))}
            />
            <output htmlFor={inputId} className="cabin__value">
              {value[cls]}
            </output>
            <p id={hintId} className="cabin__hint">
              {cap === 0
                ? `This model has no ${LABELS[cls]} seats.`
                : `Each seat takes ${SEAT_UNITS[cls]} unit${SEAT_UNITS[cls] === 1 ? "" : "s"}; up to ${room} with the other seats as they are${
                    cls === "economy" ? "" : ` (class limit ${cls === "business" ? limits.maxBusiness : limits.maxFirst})`
                  }.`}
            </p>
          </div>
        );
      })}

      <div className="cabin__space">
        <meter className="cabin__meter" min={0} max={limits.cabinUnits} value={Math.min(used, limits.cabinUnits)} aria-label="Cabin space used" />
        <p id={summaryId} className="cabin__summary" aria-live="polite">
          {totalSeats(value)} seats · {used} of {limits.cabinUnits} cabin units used · <strong>{Math.max(0, left)} left</strong>
        </p>
        <button
          type="button"
          className="button button--secondary button--small"
          disabled={left <= 0}
          onClick={() => onChange(fillWithEconomy(value, limits))}
        >
          Fill the rest with Economy
        </button>
      </div>
      {message && (
        <p id={errorId} className="field__error" role="alert">
          {message}
        </p>
      )}
    </fieldset>
  );
}
