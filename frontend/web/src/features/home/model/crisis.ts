import { paths } from "../../../shared/routing/paths";
import { HomeDashboardV1 } from "../api/homeApi";

/**
 * The crisis card (round 11, brief Part 3, ours): advice when the airline loses money on average.
 * Plain rules; the card itself is `ui/CrisisCard.tsx`.
 */

/** Shown when the seven-day average of the structural profit is below 0. Null or missing hides it. */
export function shouldShowCrisisCard(home: Pick<HomeDashboardV1, "standing">): boolean {
  const average = home.standing?.sevenDayAverage;
  return typeof average === "number" && average < 0;
}

export interface CrisisTip {
  text: string;
  link: string;
  to: string;
}

/** Five tips in our own words, each linking to the page where the player acts on it. */
export const CRISIS_TIPS: readonly CrisisTip[] = [
  { text: "Audit your routes: keep the ones that pay, fix the fares or close the rest.", link: "Check your routes", to: paths.operations },
  { text: "A loan can bridge a bad stretch while the changes take effect.", link: "Compare loans", to: paths.bank },
  { text: "Agency workers cost more than permanent staff: hire them permanently to cut the payroll.", link: "Hire staff", to: paths.staff },
  { text: "Research unlocks cheaper options and better aircraft.", link: "Open research", to: paths.research },
  { text: "Move some services to their budget side for a while to save on every passenger.", link: "Adjust services", to: paths.services }
];

/** Session key of the dismissal (one browser tab, cleared when it closes). */
export const CRISIS_DISMISSED_KEY = "am.crisisCard.dismissed";

/** Whether the player closed the card in this session. A blocked storage reads as not dismissed. */
export function isCrisisDismissed(storage: Pick<Storage, "getItem"> | null = sessionStorageOrNull()): boolean {
  try {
    return storage?.getItem(CRISIS_DISMISSED_KEY) === "1";
  } catch {
    return false;
  }
}

/** Remembers the dismissal for the session; a blocked storage is ignored (the page state still hides it). */
export function dismissCrisis(storage: Pick<Storage, "setItem"> | null = sessionStorageOrNull()): void {
  try {
    storage?.setItem(CRISIS_DISMISSED_KEY, "1");
  } catch {
    // Private mode or storage disabled: the card stays hidden until the page reloads.
  }
}

function sessionStorageOrNull(): Storage | null {
  try {
    return typeof window === "undefined" ? null : window.sessionStorage;
  } catch {
    return null;
  }
}
