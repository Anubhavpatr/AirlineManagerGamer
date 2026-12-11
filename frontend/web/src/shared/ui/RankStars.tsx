interface Props {
  rank: number;
  /** Stars always shown, filled or empty. */
  max?: number;
  className?: string;
}

/** Read-only rank as stars: `rank` filled, the rest up to `max` empty. */
export function RankStars({ rank, max = 5, className = "rank-stars" }: Props) {
  const filled = Math.max(0, rank);
  return (
    <span className={className} role="img" aria-label={`Rank ${filled}`}>
      <span aria-hidden="true">{"★".repeat(filled)}</span>
      <span className="rank-stars__empty" aria-hidden="true">
        {"★".repeat(Math.max(0, max - filled))}
      </span>
    </span>
  );
}
