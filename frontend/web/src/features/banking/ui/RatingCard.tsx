import { formatAmount } from "../../../shared/lib/format";
import { CreditRating } from "../api/bankingApi";
import { capacityLeft, judgementWord, ratingWord, scoreBar, scoreTone, signedScore } from "../model/rating";

/**
 * The credit rating (round 12, brief M-a, M-d): the rating and its word, the score bar from
 * `ratingFloor` to `nextRatingAt`, the market capacity and what is borrowed, the pending forecast and
 * the last judgements with their score change. Props only.
 */
export function RatingCard({ rating }: { rating: CreditRating }) {
  const bar = scoreBar(rating);
  return (
    <div className="rating-card" data-testid="rating-card">
      <div className="rating-card__head">
        <span className="rating-card__rating" data-testid="rating">
          {rating.rating}
        </span>
        <span className="rating-card__word">{ratingWord(rating.rating)}</span>
      </div>
      <div>
        <div
          className="rating-bar"
          role="meter"
          aria-label="Credit score towards the next rating"
          aria-valuemin={rating.ratingFloor}
          aria-valuemax={rating.nextRatingAt ?? rating.score}
          aria-valuenow={rating.score}
          aria-valuetext={bar.text}
        >
          <span className="rating-bar__fill" style={{ width: `${bar.position * 100}%` }} />
        </div>
        <div className="rating-bar__bounds" aria-hidden="true">
          <span>{rating.ratingFloor}</span>
          <span>{rating.nextRatingAt ?? "top"}</span>
        </div>
        <p className="field__hint" data-testid="score-text">
          {bar.text}
        </p>
      </div>
      <dl className="route-card__facts">
        <div>
          <dt>Market capacity</dt>
          <dd>{formatAmount(rating.marketCapacity)} cash</dd>
        </div>
        <div>
          <dt>Borrowed on the markets</dt>
          <dd>{formatAmount(rating.marketOutstanding)} cash</dd>
        </div>
        <div>
          <dt>Left to borrow</dt>
          <dd>{formatAmount(capacityLeft(rating))} cash</dd>
        </div>
      </dl>
      {rating.pending && (
        <p className="route-card__note" role="status" data-testid="rating-pending">
          Forecast waiting for its day: {formatAmount(rating.pending.forecast)} cash on {rating.pending.forecastGameDay}. No new market loan until it is judged.
        </p>
      )}
      {rating.judgements.length === 0 ? (
        <p className="field__hint">No forecast judged yet. Each market loan is judged on its forecast day: meeting it raises the score, a shortfall lowers it.</p>
      ) : (
        <table className="demand-table" data-testid="judgements">
          <caption>Last judgements (newest first)</caption>
          <thead>
            <tr>
              <th scope="col">Day</th>
              <th scope="col">Forecast</th>
              <th scope="col">Actual</th>
              <th scope="col">Judgement</th>
              <th scope="col">Score</th>
              <th scope="col">Rating after</th>
            </tr>
          </thead>
          <tbody>
            {rating.judgements.map((j) => (
              <tr key={j.loanId}>
                <th scope="row">{j.forecastGameDay}</th>
                <td>{formatAmount(j.forecast)}</td>
                <td>{j.actual === null ? "No result" : formatAmount(j.actual)}</td>
                <td>{judgementWord(j)}</td>
                <td className={`score-change--${scoreTone(j.scoreChange)}`}>{signedScore(j.scoreChange)}</td>
                <td>{j.ratingAfter}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
