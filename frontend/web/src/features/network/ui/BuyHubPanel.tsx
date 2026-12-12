import { useEffect, useRef } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { formatAmount } from "../../../shared/lib/format";
import { MarketAirport } from "../api/worldApi";
import { acceptedCategoriesText, QuoteState } from "../model/market";
import { errorMessage } from "../model/messages";
import { TrafficStars } from "./TrafficStars";

interface Props {
  airport: MarketAirport;
  quote: QuoteState | undefined;
  /** No hub yet: the wording says "first hub". */
  first: boolean;
  sending: boolean;
  error: ApiError | null;
  onConfirm: () => void;
  onCancel: () => void;
}

/** Confirm step for a hub purchase, with the server's hub quote. */
export function BuyHubPanel({ airport, quote, first, sending, error, onConfirm, onCancel }: Props) {
  const heading = useRef<HTMLHeadingElement>(null);
  const hubQuote = quote?.status === "ready" && quote.value.kind === "hub" ? quote.value.quote : null;

  useEffect(() => {
    heading.current?.focus();
  }, []);

  const priceText = hubQuote ? (hubQuote.free ? "free" : `${formatAmount(hubQuote.price)} cash`) : null;

  return (
    <section className="network__card route-detail" aria-labelledby="buy-hub-title">
      <h3 id="buy-hub-title" ref={heading} className="route-detail__title" tabIndex={-1}>
        {airport.iata} · {airport.name}
      </h3>
      <p className="route-detail__airport">
        {airport.city}, {airport.countryName}
      </p>
      <dl className="route-card__facts">
        <div>
          <dt>Passengers / year</dt>
          <dd>
            {formatAmount(airport.annualPassengers)} <TrafficStars stars={airport.trafficStars} />
          </dd>
        </div>
        <div>
          <dt>Accepted aircraft</dt>
          <dd>{acceptedCategoriesText(airport.runwayCategory)}</dd>
        </div>
        <div>
          <dt>Tax per flight</dt>
          <dd>{formatAmount(airport.taxPerFlight)} cash</dd>
        </div>
        <div>
          <dt>Hub price</dt>
          <dd>{priceText ?? "—"}</dd>
        </div>
      </dl>
      {(!quote || quote.status === "loading") && (
        <p className="network__status" role="status">
          Getting the price…
        </p>
      )}
      {quote?.status === "error" && (
        <p className="network__error" role="alert">
          {errorMessage(quote.error)}
        </p>
      )}
      {error && (
        <p className="network__error" role="alert">
          {errorMessage(error)}
        </p>
      )}
      {hubQuote && (
        <div className="route-card__confirm" role="group" aria-label="Confirm the hub">
          <p>
            {first
              ? `Make ${airport.iata} your first hub? It is free.`
              : hubQuote.free
                ? `Make ${airport.iata} one of your hubs? It is free.`
                : `Buy ${airport.iata} as a hub for ${formatAmount(hubQuote.price)} cash?`}
          </p>
          <button type="button" className="button button--primary button--small" disabled={sending} onClick={onConfirm}>
            {sending ? "Sending…" : first ? "Choose this hub" : "Buy this hub"}
          </button>
          <button type="button" className="button button--secondary button--small" onClick={onCancel}>
            Cancel
          </button>
        </div>
      )}
    </section>
  );
}
