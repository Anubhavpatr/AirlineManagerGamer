import { countdownLabel, countdownText, dueAtMs } from "../model/delivery";
import { useNow } from "../model/useClock";
import { Aircraft } from "../api/fleetApi";

/**
 * "Arrives in 9:58" for an aircraft on its way, ticking every second with a local clock (no reads).
 * Without a due time (older backend) it just says the aircraft is on its way.
 */
export function DeliveryCountdown({ aircraft }: { aircraft: Pick<Aircraft, "deliveryDueAt"> }) {
  const due = dueAtMs(aircraft);
  const now = useNow(1_000, due !== null);
  if (due === null) return <span className="delivery-countdown">On its way to your hub…</span>;
  return (
    <time className="delivery-countdown" dateTime={aircraft.deliveryDueAt ?? undefined} aria-label={countdownLabel(due, now)}>
      {countdownText(due, now)}
    </time>
  );
}
