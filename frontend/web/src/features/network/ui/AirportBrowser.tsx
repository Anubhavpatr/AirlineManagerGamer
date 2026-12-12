import { useEffect, useId, useRef, useState } from "react";
import { formatAmount, formatCompact } from "../../../shared/lib/format";
import { MarketAirport } from "../api/worldApi";
import { BrowserMode, QuoteState, quotedDistance, sortAirports, SortKey, unavailableReason } from "../model/market";
import { AirportBrowserModel, Loadable } from "../model/useAirportBrowser";
import { TrafficStars } from "./TrafficStars";

interface Props {
  /** Hub mode prices airports as hubs; route mode prices routes from `originIata`. */
  mode: BrowserMode;
  model: AirportBrowserModel;
  /** Server quotes by IATA code (from useQuotes). */
  quotes: Readonly<Record<string, QuoteState>>;
  /** Route mode: the hub the route starts at. */
  originIata?: string | null;
  /** Hub mode: airports that are already the player's hubs. */
  ownedHubIatas?: ReadonlySet<string>;
  /** Route mode: destinations already flown from the origin. */
  servedIatas?: ReadonlySet<string>;
  selectedIata: string | null;
  onChoose: (airport: MarketAirport) => void;
}

const NONE: ReadonlySet<string> = new Set();

function StepStatus<T>({ state, what, onRetry }: { state: Loadable<T>; what: string; onRetry: () => void }) {
  if (state.status === "loading")
    return (
      <p className="network__status" role="status">
        Loading {what}…
      </p>
    );
  if (state.status === "error")
    return (
      <div className="network__status">
        <p role="alert">{state.message}</p>
        <button type="button" className="button button--secondary button--small" onClick={onRetry}>
          Try again
        </button>
      </div>
    );
  return null;
}

function PriceCell({ mode, state }: { mode: BrowserMode; state: QuoteState | undefined }) {
  if (!state) return <span className="muted">—</span>;
  if (state.status === "loading")
    return (
      <span className="muted" aria-label="Getting the price">
        …
      </span>
    );
  if (state.status === "error") return <span className="muted">No price</span>;
  const { value } = state;
  if (value.kind === "hub") {
    return value.quote.free ? <strong className="price price--free">Free</strong> : <strong className="price">{formatAmount(value.quote.price)}</strong>;
  }
  const q = value.quote;
  return (
    <span className="price-stack">
      <strong className="price">{formatAmount(q.price)}</strong>
      {q.discountPercent > 0 && (
        <span className="discount-badge" aria-label={`${q.discountPercent} percent off ${formatAmount(q.grossPrice)}`}>
          −{q.discountPercent} %
        </span>
      )}
    </span>
  );
}

/**
 * Browse the world to an airport: continents, then a continent's countries, then a country's
 * airports as a table with the server's prices. Props only: the page owns the data hooks.
 */
export function AirportBrowser({ mode, model, quotes, originIata = null, ownedHubIatas = NONE, servedIatas = NONE, selectedIata, onChoose }: Props) {
  const { step } = model;
  const headingId = useId();
  const heading = useRef<HTMLHeadingElement>(null);
  const [sortBy, setSortBy] = useState<SortKey>("passengers");
  const stepKey = step.level === "continents" ? "world" : step.level === "countries" ? step.continent.code : `${step.continent.code}/${step.country.code}`;
  const firstRender = useRef(true);

  useEffect(() => {
    // Moving between steps moves focus to the new step's heading (not on first render).
    if (firstRender.current) {
      firstRender.current = false;
      return;
    }
    heading.current?.focus();
  }, [stepKey]);

  useEffect(() => {
    if (mode === "hub") setSortBy("passengers");
  }, [mode]);

  const title =
    step.level === "continents" ? "Choose a continent" : step.level === "countries" ? `Countries in ${step.continent.name}` : `Airports in ${step.country.name}`;

  return (
    <section className="airport-browser" aria-labelledby={headingId}>
      <nav className="crumbs" aria-label="Where you are in the world">
        <ol>
          <li>
            {step.level === "continents" ? (
              <span aria-current="location">World</span>
            ) : (
              <button type="button" className="crumbs__link" onClick={() => model.back("continents")}>
                World
              </button>
            )}
          </li>
          {step.level !== "continents" && (
            <li>
              {step.level === "countries" ? (
                <span aria-current="location">{step.continent.name}</span>
              ) : (
                <button type="button" className="crumbs__link" onClick={() => model.back("countries")}>
                  {step.continent.name}
                </button>
              )}
            </li>
          )}
          {step.level === "airports" && (
            <li>
              <span aria-current="location">{step.country.name}</span>
            </li>
          )}
        </ol>
      </nav>
      <h3 id={headingId} ref={heading} className="airport-browser__title" tabIndex={-1}>
        {title}
      </h3>

      {step.level === "continents" && (
        <>
          <StepStatus state={model.continents} what="continents" onRetry={model.retry} />
          {model.continents.status === "ready" && (
            <ul className="market-list" aria-label="Continents">
              {model.continents.data.map((c) => (
                <li key={c.code}>
                  <button type="button" className="market-tile" onClick={() => model.openContinent(c)}>
                    <span className="market-tile__name">{c.name}</span>
                    <span className="market-tile__count">
                      {c.countries} {c.countries === 1 ? "country" : "countries"} · {c.airports} {c.airports === 1 ? "airport" : "airports"}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </>
      )}

      {step.level === "countries" && (
        <>
          <StepStatus state={model.countries} what="countries" onRetry={model.retry} />
          {model.countries.status === "ready" &&
            (model.countries.data.length === 0 ? (
              <p className="network__empty">No countries with airports here yet.</p>
            ) : (
              <ul className="market-list" aria-label={`Countries in ${step.continent.name}`}>
                {model.countries.data.map((c) => (
                  <li key={c.code}>
                    <button type="button" className="market-tile" onClick={() => model.openCountry(c)}>
                      <span className="market-tile__name">{c.name}</span>
                      <span className="market-tile__count">
                        {c.airports} {c.airports === 1 ? "airport" : "airports"}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            ))}
        </>
      )}

      {step.level === "airports" && (
        <>
          <StepStatus state={model.airports} what="airports" onRetry={model.retry} />
          {model.airports.status === "ready" && (
            <AirportTable
              mode={mode}
              country={step.country.name}
              airports={model.airports.data}
              quotes={quotes}
              sortBy={sortBy}
              onSort={setSortBy}
              originIata={originIata}
              ownedHubIatas={ownedHubIatas}
              servedIatas={servedIatas}
              selectedIata={selectedIata}
              onChoose={onChoose}
            />
          )}
        </>
      )}
    </section>
  );
}

interface TableProps {
  mode: BrowserMode;
  country: string;
  airports: MarketAirport[];
  quotes: Readonly<Record<string, QuoteState>>;
  sortBy: SortKey;
  onSort: (key: SortKey) => void;
  originIata: string | null;
  ownedHubIatas: ReadonlySet<string>;
  servedIatas: ReadonlySet<string>;
  selectedIata: string | null;
  onChoose: (airport: MarketAirport) => void;
}

function AirportTable({ mode, country, airports, quotes, sortBy, onSort, originIata, ownedHubIatas, servedIatas, selectedIata, onChoose }: TableProps) {
  const sortId = useId();
  const rowPrefix = useId();
  const route = mode === "route";
  const sorted = sortAirports(airports, sortBy, quotes);
  const ctx = { mode, originIata, ownedHubIatas, servedIatas, quotes };

  if (airports.length === 0) return <p className="network__empty">No airports in {country} yet.</p>;

  return (
    <div className="airport-table-wrap">
      {route && (
        <div className="airport-table__sort">
          <label htmlFor={sortId}>Sort airports by</label>
          <select id={sortId} className="select" value={sortBy} onChange={(e) => onSort(e.target.value as SortKey)}>
            <option value="passengers">Passengers (busiest first)</option>
            <option value="distance">Distance from {originIata} (nearest first)</option>
          </select>
        </div>
      )}
      <table className="airport-table">
        <caption className="visually-hidden">
          Airports in {country}, {sortBy === "passengers" ? "busiest first" : "nearest first"}
        </caption>
        <thead>
          <tr>
            <th scope="col">Airport</th>
            <th scope="col">City</th>
            <th scope="col" aria-sort={sortBy === "passengers" ? "descending" : "none"}>
              Passengers / year
            </th>
            <th scope="col">Runway</th>
            {route && (
              <th scope="col" aria-sort={sortBy === "distance" ? "ascending" : "none"}>
                Distance
              </th>
            )}
            <th scope="col">Tax / flight</th>
            <th scope="col">{route ? "Route price" : "Hub price"}</th>
            <th scope="col">
              <span className="visually-hidden">Action</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {sorted.map((a) => {
            const reason = unavailableReason(a, ctx);
            const reasonId = `${rowPrefix}-why-${a.iata}`;
            const selected = a.iata === selectedIata;
            const distance = quotedDistance(quotes[a.iata]);
            const quoteState = quotes[a.iata];
            return (
              <tr key={a.iata} className={`airport-row${reason ? " airport-row--disabled" : ""}${selected ? " airport-row--selected" : ""}`} data-testid={`airport-${a.iata}`}>
                <th scope="row" data-label="Airport">
                  <span className="airport-row__name">{a.name}</span> <span className="airport-row__iata">{a.iata}</span>
                </th>
                <td data-label="City">{a.city}</td>
                <td data-label="Passengers / year">
                  <span className="airport-row__pax" title={`${formatAmount(a.annualPassengers)} passengers a year`}>
                    {formatCompact(a.annualPassengers)}
                  </span>{" "}
                  <TrafficStars stars={a.trafficStars} />
                </td>
                <td data-label="Runway">Cat. {a.runwayCategory}</td>
                {route && (
                  <td data-label="Distance">
                    {distance !== null ? (
                      `${formatAmount(distance)} km`
                    ) : quoteState?.status === "loading" ? (
                      <span className="muted">…</span>
                    ) : (
                      <span className="muted">—</span>
                    )}
                  </td>
                )}
                <td data-label="Tax / flight">{formatAmount(a.taxPerFlight)}</td>
                <td data-label={route ? "Route price" : "Hub price"}>
                  <PriceCell mode={mode} state={reason ? undefined : quoteState} />
                </td>
                <td className="airport-row__action">
                  <button
                    type="button"
                    className={`button button--small ${selected ? "button--primary" : "button--secondary"}`}
                    disabled={reason !== null}
                    aria-pressed={selected}
                    aria-label={`Choose ${a.name} (${a.iata})`}
                    aria-describedby={reason ? reasonId : undefined}
                    onClick={() => onChoose(a)}
                  >
                    {selected ? "Chosen" : "Choose"}
                  </button>
                  {reason && (
                    <span id={reasonId} className="airport-row__reason">
                      {reason}
                    </span>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
