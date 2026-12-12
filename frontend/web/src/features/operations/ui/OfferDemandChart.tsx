import { formatAmount } from "../../../shared/lib/format";
import { RouteMarket, SEAT_CLASSES } from "../api/operationsApi";
import { CLASS_LABELS } from "../model/fares";
import { barShares, OFFER_LEVEL_LABELS, offerLevel } from "../model/offerLevel";

interface Props {
  market: Pick<RouteMarket, "demandPerDay" | "offeredSeatsPerDay" | "loadFactor">;
}

const percent = (fraction: number) => `${Math.round(fraction * 100)} %`;

/**
 * Offer against demand per class, per day: two bars (demand, seats) scaled to the larger of the
 * two, coloured by `offerLevel`, and the level in words so colour is never the only signal.
 */
export function OfferDemandChart({ market }: Props) {
  return (
    <table className="offer-chart">
      <caption className="visually-hidden">Offer against demand per class, per day</caption>
      <thead className="visually-hidden">
        <tr>
          <th scope="col">Class</th>
          <th scope="col">Demand and seats</th>
          <th scope="col">Load factor</th>
          <th scope="col">Level</th>
        </tr>
      </thead>
      <tbody>
        {SEAT_CLASSES.map((c) => {
          const demand = market.demandPerDay[c];
          const offer = market.offeredSeatsPerDay[c];
          const level = offerLevel(demand, offer);
          const share = barShares(demand, offer);
          return (
            <tr key={c} className={`offer-chart__row offer-level--${level}`} data-testid={`offer-${c}`} data-level={level}>
              <th scope="row" className="offer-chart__class">
                {CLASS_LABELS[c]}
              </th>
              <td className="offer-chart__bars">
                <div className="offer-chart__bar-line">
                  <span className="offer-chart__bar offer-chart__bar--demand" style={{ width: `${share.demand * 100}%` }} aria-hidden="true" />
                  <span className="offer-chart__figure">{formatAmount(demand)} pax/day</span>
                </div>
                <div className="offer-chart__bar-line">
                  <span className="offer-chart__bar offer-chart__bar--offer" style={{ width: `${share.offer * 100}%` }} aria-hidden="true" />
                  <span className="offer-chart__figure">{formatAmount(offer)} seats/day</span>
                </div>
              </td>
              <td className="offer-chart__load" title="Load factor">
                {percent(market.loadFactor[c])}
              </td>
              <td className="offer-chart__level">{OFFER_LEVEL_LABELS[level]}</td>
            </tr>
          );
        })}
      </tbody>
    </table>
  );
}
