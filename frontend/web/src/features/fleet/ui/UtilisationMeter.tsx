import { UTILISATION_TARGET, utilisationLevel, utilisationPercent } from "../model/schedule";

const TARGET = UTILISATION_TARGET * 100;
const LEVEL_TEXT = { good: `Meets the ${TARGET} % target`, low: `Below the ${TARGET} % target` } as const;

/** Share of the week flown, with a marker at the 90 % target: green at or above it, amber below, and words for both. */
export function UtilisationMeter({ fraction }: { fraction: number }) {
  const percent = utilisationPercent(fraction);
  const level = utilisationLevel(fraction);
  return (
    <div className={`utilisation utilisation--${level}`} data-level={level}>
      <div
        className="utilisation__track"
        role="meter"
        aria-label="Utilisation"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        aria-valuetext={`${percent} %, ${LEVEL_TEXT[level].toLowerCase()}`}
      >
        <div className="utilisation__fill" style={{ width: `${Math.min(100, percent)}%` }} />
        <div className="utilisation__target" style={{ left: `${TARGET}%` }} aria-hidden="true" />
      </div>
      <span className="utilisation__text">
        {percent} % of the week · {LEVEL_TEXT[level]}
      </span>
    </div>
  );
}
