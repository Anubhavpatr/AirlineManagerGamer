import { HomeDashboardV1 } from "../api/homeApi";

interface Props {
  player: HomeDashboardV1["player"];
  airline: HomeDashboardV1["airline"];
}

function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]!.toUpperCase())
    .join("");
}

export function PlayerBadge({ player, airline }: Props) {
  const name = player?.displayName ?? "…";
  const rank = player?.rank ?? 0;
  return (
    <section className="player-badge" aria-label="Player">
      <div className="player-badge__avatar" aria-hidden="true">
        {player?.avatarUrl ? <img src={player.avatarUrl} alt="" /> : <span>{initials(name)}</span>}
      </div>
      <div>
        <div className="player-badge__name" data-testid="player-name">
          {name}
        </div>
        <div className="player-badge__rank" aria-label={`Rank ${rank}`}>
          {"★".repeat(rank)}
          <span className="player-badge__rank-empty">{"★".repeat(Math.max(0, 5 - rank))}</span>
        </div>
        <div className="player-badge__airline">{airline ? `${airline.name} · ${airline.hubIata}` : "No airline yet"}</div>
      </div>
    </section>
  );
}
