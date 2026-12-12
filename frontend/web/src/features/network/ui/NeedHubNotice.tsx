import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";

/** Shown wherever a route needs a hub and the player has no ACTIVE one yet. */
export function NeedHubNotice() {
  return (
    <div className="hub-cta" role="region" aria-label="You need a hub first">
      <p className="hub-cta__title">You need a hub first</p>
      <p className="hub-cta__text">Every route starts at one of your hubs. Your first hub costs nothing.</p>
      <Link to={paths.hubs} className="button button--primary hub-cta__link">
        Choose your first hub (free)
      </Link>
    </div>
  );
}
