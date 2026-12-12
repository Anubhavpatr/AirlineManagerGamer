import { useEffect, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Fares, RouteMarket, SEAT_CLASSES } from "../api/operationsApi";
import { draftOf, FareDraft, faresOf, GameClockReading } from "../model/fares";
import { profitTone, signedAmount } from "../model/profit";
import { RouteStudy } from "../model/useStudies";
import { FaresForm } from "./FaresForm";
import { OfferDemandChart } from "./OfferDemandChart";
import { StudyPanel } from "./StudyPanel";

interface Props {
  market: RouteMarket;
  gameClock: GameClockReading | null;
  saving: boolean;
  fareError: string | null;
  onSaveFares: (fares: Fares) => void;
  study: RouteStudy;
  onSimulate: (fares: Fares) => void;
  onAudit: () => void;
  onRecheckStudy: () => void;
}

const sum = (perClass: Record<(typeof SEAT_CLASSES)[number], number>) => SEAT_CLASSES.reduce((total, c) => total + perClass[c], 0);

/** One open route: its figures, the offer-against-demand chart, its fares and its studies. Props only. */
export function RouteMarketCard({ market, gameClock, saving, fareError, onSaveFares, study, onSimulate, onAudit, onRecheckStudy }: Props) {
  const [draft, setDraft] = useState<FareDraft>(() => draftOf(market.fares));
  const { economy, business, first } = market.fares;
  // The server's fares changed (saved here, or read again): start over from them.
  useEffect(() => setDraft(draftOf({ economy, business, first })), [economy, business, first]);

  const tone = profitTone(market.estimatedDailyProfit);
  const titleId = `route-market-${market.routeId}`;
  return (
    <li className="route-card" aria-labelledby={titleId} data-testid={`market-${market.routeId}`}>
      <div className="route-card__head">
        <h3 id={titleId} className="route-card__name">
          {market.from} → {market.to}
        </h3>
        <span className={`profit profit--${tone}`} title="Estimated daily profit">
          {signedAmount(market.estimatedDailyProfit)} cash/day
        </span>
      </div>
      <dl className="route-card__facts">
        <div>
          <dt>Demand per day</dt>
          <dd>{formatAmount(sum(market.demandPerDay))} pax</dd>
        </div>
        <div>
          <dt>Seats per day</dt>
          <dd>{formatAmount(sum(market.offeredSeatsPerDay))}</dd>
        </div>
        <div>
          <dt>Estimated daily profit</dt>
          <dd>{signedAmount(market.estimatedDailyProfit)} cash</dd>
        </div>
      </dl>
      <OfferDemandChart market={market} />
      <FaresForm
        routeId={market.routeId}
        fares={market.fares}
        referenceFares={market.referenceFares}
        faresChangeableAt={market.faresChangeableAt}
        gameClock={gameClock}
        draft={draft}
        onDraftChange={setDraft}
        saving={saving}
        error={fareError}
        onSave={onSaveFares}
      />
      <StudyPanel
        from={market.from}
        to={market.to}
        draftFares={faresOf(draft, market.referenceFares)}
        state={study}
        onSimulate={onSimulate}
        onAudit={onAudit}
        onRecheck={onRecheckStudy}
      />
    </li>
  );
}
