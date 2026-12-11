import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { HomeHub } from "../api/homeApi";

interface Props {
  /** From the read model; undefined means home-view does not report hubs yet ("unknown"). */
  hubs: HomeHub[] | undefined;
}

/**
 * The first step of the game: choosing a hub. Shown only when the read model says the player has
 * none (an empty list); a missing list is unknown and shows nothing.
 */
export function FirstHubCallToAction({ hubs }: Props) {
  if (!Array.isArray(hubs) || hubs.length > 0) return null;
  return (
    <aside className="first-hub" aria-labelledby="first-hub-title">
      <h2 id="first-hub-title" className="first-hub__title">
        Start your airline
      </h2>
      <p className="first-hub__text">Pick the airport your routes will start from. Your first hub costs nothing.</p>
      <Link to={paths.hubs} className="button button--primary">
        Choose your first hub (free)
      </Link>
    </aside>
  );
}
