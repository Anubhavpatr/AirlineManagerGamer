import { Link } from "react-router-dom";
import { initials } from "../../../shared/lib/initials";
import { paths } from "../../../shared/routing/paths";
import { RankStars } from "../../../shared/ui/RankStars";
import { HomeDashboardV1 } from "../api/homeApi";

interface Props {
  player: HomeDashboardV1["player"];
  airline: HomeDashboardV1["airline"];
}

/** Name, avatar, rank and airline. The whole badge links to the Profile page. */
export function PlayerBadge({ player, airline }: Props) {
  const name = player?.displayName ?? "…";
  const rank = player?.rank ?? 0;
  return (
    <section className="player-badge-wrap" aria-label="Player">
      <Link to={paths.profile} className="player-badge" title="Edit your profile">
        <div className="player-badge__avatar" aria-hidden="true">
          {player?.avatarUrl ? <img src={player.avatarUrl} alt="" /> : <span>{initials(name)}</span>}
        </div>
        <div>
          <div className="player-badge__name" data-testid="player-name">
            {name}
          </div>
          <RankStars rank={rank} className="rank-stars player-badge__rank" />
          <div className="player-badge__airline">{airline ? `${airline.name} · ${airline.hubIata}` : "No airline yet"}</div>
        </div>
        <span className="visually-hidden"> (edit profile)</span>
      </Link>
    </section>
  );
}
