import { IconButton } from "../../../shared/ui/IconButton";
import { HomeDashboardV1 } from "../api/homeApi";

interface Props {
  badges: HomeDashboardV1["badges"];
}

const SOON = "Coming soon";

/** Entry points to the rest of the game. Disabled until their contexts exist. */
export function ActionDock({ badges }: Props) {
  return (
    <nav className="action-dock" aria-label="Actions">
      <IconButton icon="✈" label="Fleet" disabled hint={SOON} />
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
