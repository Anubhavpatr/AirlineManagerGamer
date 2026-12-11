import { useEffect, useRef } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { MarketAirport } from "../api/worldApi";
import { QuoteState, quotedDistance } from "../model/market";
import { AuditState } from "../model/useAudit";
import { OpeningState } from "../model/useRouteOpening";
import { AuditPanel } from "./AuditPanel";
import { OpenRoutePanel } from "./OpenRoutePanel";
import { TrafficStars } from "./TrafficStars";

interface Props {
  originIata: string;
  airport: MarketAirport;
  quote: QuoteState | undefined;
  audit: AuditState;
  onRequestAudit: () => void;
  onRecheckAudit: () => void;
  opening: OpeningState;
  onOpen: () => void;
  onRecheckOpening: () => void;
  onAnother: () => void;
}

/** The chosen destination: its facts, a paid audit, and opening the route at the quoted price. */
export function RouteDetailPanel(props: Props) {
  const { originIata, airport, quote } = props;
  const heading = useRef<HTMLHeadingElement>(null);
  const distance = quotedDistance(quote);

  useEffect(() => {
    heading.current?.focus();
  }, []);

  return (
    <section className="network__card route-detail" aria-labelledby="route-detail-title">
      <h3 id="route-detail-title" ref={heading} className="route-detail__title" tabIndex={-1}>
        {originIata} → {airport.iata}
      </h3>
      <p className="route-detail__airport">
        {airport.name}, {airport.city}, {airport.countryName}
      </p>
      <dl className="route-card__facts">
        <div>
          <dt>Passengers / year</dt>
          <dd>
            {formatAmount(airport.annualPassengers)} <TrafficStars stars={airport.trafficStars} />
          </dd>
        </div>
        <div>
          <dt>Runway</dt>
          <dd>Category {airport.runwayCategory}</dd>
        </div>
        <div>
          <dt>Tax per flight</dt>
          <dd>{formatAmount(airport.taxPerFlight)} cash</dd>
        </div>
        <div>
          <dt>Distance</dt>
          <dd>{distance === null ? "—" : `${formatAmount(distance)} km`}</dd>
        </div>
      </dl>
      <AuditPanel from={originIata} to={airport.iata} audit={props.audit} onRequest={props.onRequestAudit} onRecheck={props.onRecheckAudit} />
      <OpenRoutePanel
        from={originIata}
        to={airport.iata}
        quote={quote}
        opening={props.opening}
        onOpen={props.onOpen}
        onRecheck={props.onRecheckOpening}
        onAnother={props.onAnother}
      />
    </section>
  );
}
