import { WEAR_LABELS, wearLevel } from "../model/messages";

/** Wear as a bar with its percentage and a word for the level, so colour is never the only cue. */
export function WearBar({ percent }: { percent: number }) {
  const value = Math.round(Math.min(100, Math.max(0, percent)));
  const level = wearLevel(value);
  return (
    <div className={`wear wear--${level}`}>
      <div
        className="wear__track"
        role="meter"
        aria-label="Wear"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={value}
        aria-valuetext={`${value}% wear, ${WEAR_LABELS[level]}`}
      >
        <div className="wear__fill" style={{ width: `${value}%` }} />
      </div>
      <span className="wear__text">
        {value}% · {WEAR_LABELS[level]}
      </span>
    </div>
  );
}
