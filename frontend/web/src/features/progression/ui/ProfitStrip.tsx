import { StripPoint, stripDescription, stripLayout } from "../model/strip";

interface Props {
  points: ReadonlyArray<StripPoint>;
  /** What the marker stands for in the text alternative ("flown"). */
  markerName?: string;
  /** A smaller strip for Home. */
  compact?: boolean;
  testId?: string;
}

/**
 * The 7-day strip: one bar per game day (structural profit, gains up and losses down from the zero
 * line), the flown profit as a marker line, a missing day as a dashed outline. The figure is one
 * image for screen readers, named by the whole series in words (decision 7).
 */
export function ProfitStrip({ points, markerName = "flown", compact = false, testId = "profit-strip" }: Props) {
  if (points.length === 0) return null;
  const layout = stripLayout(points);
  const label = stripDescription(points, markerName);
  return (
    <div className={`profit-strip${compact ? " profit-strip--compact" : ""}`} role="img" aria-label={label} title={label} data-testid={testId}>
      <span className="profit-strip__baseline" style={{ bottom: `${layout.baselinePct}%` }} aria-hidden="true" />
      {layout.bars.map((bar) => (
        <span key={bar.gameDay} className="profit-strip__day" aria-hidden="true" data-testid={`${testId}-${bar.gameDay}`} data-missing={bar.missing} data-tone={bar.tone}>
          {bar.missing ? (
            <span className="profit-strip__bar profit-strip__bar--missing" />
          ) : (
            <span className={`profit-strip__bar profit-strip__bar--${bar.tone}`} style={{ bottom: `${bar.bottomPct}%`, height: `${bar.heightPct}%` }} />
          )}
          {bar.markerPct !== null && <span className="profit-strip__marker" style={{ bottom: `${bar.markerPct}%` }} />}
        </span>
      ))}
    </div>
  );
}
