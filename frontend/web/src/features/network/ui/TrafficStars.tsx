const MAX = 5;

/** Traffic stars 1..5 as filled and empty ★ glyphs, with "Traffic 3 of 5 stars" for screen readers. */
export function TrafficStars({ stars }: { stars: number }) {
  const filled = Math.max(0, Math.min(MAX, Math.round(stars)));
  return (
    <span className="traffic-stars" role="img" aria-label={`Traffic ${filled} of ${MAX} stars`} title={`Traffic ${filled} of ${MAX}`}>
      <span aria-hidden="true">{"★".repeat(filled)}</span>
      <span className="traffic-stars__empty" aria-hidden="true">
        {"★".repeat(MAX - filled)}
      </span>
    </span>
  );
}
