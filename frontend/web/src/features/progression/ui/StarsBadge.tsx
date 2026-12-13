import { starsView } from "../model/stars";

interface Props {
  stars: number | null | undefined;
  tier: string | null | undefined;
}

/** "★ 3 · Regional", or "no stars yet" when there are none or nothing is known. Props only. */
export function StarsBadge({ stars, tier }: Props) {
  const view = starsView(stars, tier);
  return (
    <span className={`stars-badge stars-badge--${view.tier.toLowerCase()}`} role="img" aria-label={view.label} data-testid="stars-badge">
      <span className="stars-badge__stars" aria-hidden="true">
        {view.text}
      </span>
      {view.tierLabel && (
        <span className="stars-badge__tier" aria-hidden="true">
          {view.tierLabel}
        </span>
      )}
    </span>
  );
}
