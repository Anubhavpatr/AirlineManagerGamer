import { paths } from "../../../shared/routing/paths";
import { IconButton } from "../../../shared/ui/IconButton";
import { IconLink } from "../../../shared/ui/IconLink";
import { HomeDashboardV1, HomeFleet } from "../api/homeApi";

interface Props {
  badges: HomeDashboardV1["badges"];
  /** Null until the read model has a fleet: then no count is shown. */
  fleet?: HomeFleet | null;
}

const SOON = "Coming soon";

/** "3 aircraft, 1 unassigned" for screen readers; "3 · 1 idle" under the icon. */
function fleetCaption(fleet: HomeFleet): { text: string; label: string } {
  const aircraft = `${fleet.aircraft} aircraft`;
  if (fleet.unassigned <= 0) return { text: String(fleet.aircraft), label: aircraft };
  return { text: `${fleet.aircraft} · ${fleet.unassigned} idle`, label: `${aircraft}, ${fleet.unassigned} unassigned` };
}

/** Entry points to the rest of the game. Network, Hubs and Fleet are live; the others stay disabled until their contexts exist. */
export function ActionDock({ badges, fleet = null }: Props) {
  const fleetInfo = fleet ? fleetCaption(fleet) : null;
  return (
    <nav className="action-dock" aria-label="Actions">
      <IconLink icon="⇄" label="Network" to={paths.network} />
      <IconLink icon="◎" label="Hubs" to={paths.hubs} />
      <IconLink icon="✈" label="Fleet" to={paths.fleet} caption={fleetInfo?.text} description={fleetInfo?.label} />
      <IconButton icon="⌂" label="Hangar" disabled hint={SOON} />
      <IconButton icon="▦" label="HQ" disabled hint={SOON} />
      <IconButton icon="☑" label="Tasks" badge={badges.tasks} disabled hint={SOON} />
      <IconButton icon="⚗" label="Research" badge={badges.research} disabled hint={SOON} />
      <IconButton icon="⛁" label="Duty Free" disabled hint={SOON} />
      <IconButton icon="✪" label="Lottery" badge={badges.lottery} disabled hint={SOON} />
      <IconButton icon="↗" label="Stock" badge={badges.stock} disabled hint={SOON} />
      <IconButton icon="✉" label="News" disabled hint={SOON} />
      <IconButton icon="☏" label="Chat" disabled hint={SOON} />
    </nav>
  );
}
