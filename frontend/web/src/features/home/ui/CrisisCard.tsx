import { useState } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { HomeDashboardV1 } from "../api/homeApi";
import { CRISIS_TIPS, dismissCrisis, isCrisisDismissed, shouldShowCrisisCard } from "../model/crisis";

interface Props {
  standing: HomeDashboardV1["standing"];
}

/**
 * Advice when the seven-day average of the structural profit is negative (round 11, ours): five
 * tips, each a link to the page where the player acts. Dismissible for the session.
 */
export function CrisisCard({ standing }: Props) {
  const [dismissed, setDismissed] = useState(() => isCrisisDismissed());
  if (dismissed || !shouldShowCrisisCard({ standing })) return null;
  const average = standing?.sevenDayAverage ?? 0;

  return (
    <section className="crisis-card" aria-labelledby="crisis-title" data-testid="crisis-card">
      <h2 id="crisis-title">Your airline is losing money</h2>
      <p>
        Over the last seven days you lost {formatAmount(-average)} cash a day on average. A few moves that usually help:
      </p>
      <ul>
        {CRISIS_TIPS.map((tip) => (
          <li key={tip.to}>
            {tip.text} <Link to={tip.to}>{tip.link}</Link>
          </li>
        ))}
      </ul>
      <button
        type="button"
        className="crisis-card__close"
        aria-label="Dismiss the advice for this session"
        onClick={() => {
          dismissCrisis();
          setDismissed(true);
        }}
      >
        <span aria-hidden="true">×</span>
      </button>
    </section>
  );
}
