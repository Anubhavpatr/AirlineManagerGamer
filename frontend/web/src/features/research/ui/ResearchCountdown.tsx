import { useNow } from "../../../shared/lib/useClock";
import { researchCountdownLabel, researchCountdownText } from "../model/time";

/** "Completes in 4:59", ticking every second. Only this element re-renders; nothing is read. */
export function ResearchCountdown({ completesAt }: { completesAt: number }) {
  const now = useNow(1000);
  return (
    <span className="research-countdown" aria-label={researchCountdownLabel(completesAt, now)}>
      {researchCountdownText(completesAt, now)}
    </span>
  );
}
