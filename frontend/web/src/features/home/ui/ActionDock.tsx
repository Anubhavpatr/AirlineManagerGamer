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

/**
 * "3 aircraft, 1 unassigned, 2 on order" for screen readers; "3 · 1 idle · 2 on order" under the
 * icon. Idle and on-order parts are left out at 0 (or when the read model has no `onOrder` yet).
 */
export function fleetCaption(fleet: HomeFleet): { text: string; label: string } {
  const text = [String(fleet.aircraft)];
  const label = [`${fleet.aircraft} aircraft`];
  if (fleet.unassigned > 0) {
    text.push(`${fleet.unassigned} idle`);
    label.push(`${fleet.unassigned} unassigned`);
  }
  if ((fleet.onOrder ?? 0) > 0) {
    text.push(`${fleet.onOrder} on order`);
    label.push(`${fleet.onOrder} on order`);
  }
  return { text: text.join(" · "), label: label.join(", ") };
}

/** Entry points to the rest of the game. Network, Hubs, Fleet, Operations, Research, Bank, Standing, Staff, Services and Cargo are live; the others stay disabled until their contexts exist. */
export function ActionDock({ badges, fleet = null }: Props) {
  const fleetInfo = fleet ? fleetCaption(fleet) : null;
  return (
    <nav className="action-dock" aria-label="Actions">
      <IconLink icon="⇄" label="Network" to={paths.network} />
      <IconLink icon="◎" label="Hubs" to={paths.hubs} />
      <IconLink icon="✈" label="Fleet" to={paths.fleet} caption={fleetInfo?.text} description={fleetInfo?.label} />
      <IconLink icon="$" label="Operations" to={paths.operations} />
      <IconLink icon="⚗" label="Research" to={paths.research} badge={badges.research} />
      <IconLink icon="¤" label="Bank" to={paths.bank} />
      <IconLink icon="★" label="Standing" to={paths.standing} />
      <IconLink icon="☺" label="Staff" to={paths.staff} />
      <IconLink icon="✦" label="Services" to={paths.services} />
      <IconLink icon="▣" label="Cargo" to={paths.cargo} />
      <IconButton icon="⌂" label="Hangar" disabled hint={SOON} />
      <IconButton icon="▦" label="HQ" disabled hint={SOON} />
      <IconButton icon="☑" label="Tasks" badge={badges.tasks} disabled hint={SOON} />
      <IconButton icon="⛁" label="Duty Free" disabled hint={SOON} />
      <IconButton icon="✪" label="Lottery" badge={badges.lottery} disabled hint={SOON} />
      <IconButton icon="↗" label="Stock" badge={badges.stock} disabled hint={SOON} />
      <IconButton icon="✉" label="News" disabled hint={SOON} />
      <IconButton icon="☏" label="Chat" disabled hint={SOON} />
    </nav>
  );
}
