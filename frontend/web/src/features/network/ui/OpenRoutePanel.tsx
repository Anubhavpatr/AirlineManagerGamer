import { useState } from "react";
import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { formatAmount } from "../../../shared/lib/format";
import { RouteQuote } from "../api/networkApi";
import { QuoteState } from "../model/market";
import { cancelReasonText, errorMessage } from "../model/messages";
import { OpeningState } from "../model/useRouteOpening";

interface Props {
  from: string;
  to: string;
  quote: QuoteState | undefined;
  opening: OpeningState;
  onOpen: () => void;
  onRecheck: () => void;
  /** After a settled request: pick another destination. */
  onAnother: () => void;
}

function Price({ quote }: { quote: RouteQuote }) {
  return (
    <div className="route-price">
      <p className="route-price__line">
        <strong className="route-price__net">{formatAmount(quote.price)} cash</strong>
        {quote.discountPercent > 0 && (
          <>
            {" "}
            <s className="route-price__gross">
              <span className="visually-hidden">was </span>
              {formatAmount(quote.grossPrice)}
            </s>{" "}
            <span className="discount-badge">−{quote.discountPercent} %</span>
          </>
        )}
      </p>
      <p className="route-price__note">
        {quote.discountPercent > 0 ? (
          <>
            Subsidies shrink with every route you open at {quote.from}. After this one, the next route from {quote.from} gets{" "}
            {quote.nextDiscountPercent} % off.
          </>
        ) : (
          <>
            No subsidy is left at {quote.from}: routes from it cost the full price. <Link to={paths.hubs}>Buy another hub</Link> to get cheaper routes
            again.
          </>
        )}
      </p>
    </div>
  );
}

/** The route's price as the server quotes it, a confirm step, then the opening's progress. */
export function OpenRoutePanel({ from, to, quote, opening, onOpen, onRecheck, onAnother }: Props) {
  const [confirming, setConfirming] = useState(false);
  /** The quoted price the player agreed to, to tell them if the charge differs. */
  const [agreedPrice, setAgreedPrice] = useState<number | null>(null);
  const ready = quote?.status === "ready" && quote.value.kind === "route" ? quote.value.quote : null;
  const busy = opening.status === "sending" || opening.status === "pending";
  const settled = opening.status === "settled" ? opening : null;
  const opened = settled?.route.status === "ACTIVE";
  const charged = opening.status === "pending" ? opening.accepted.cost : settled ? settled.accepted.cost : null;

  return (
    <section className="detail-section" aria-labelledby="open-title">
      <h4 id="open-title" className="detail-section__title">
        Open route
      </h4>
      {!opened && (!quote || quote.status === "loading") && (
        <p className="network__status" role="status">
          Getting the price…
        </p>
      )}
      {!opened && quote?.status === "error" && (
        <p className="network__error" role="alert">
          {errorMessage(quote.error)}
        </p>
      )}
      {ready && !opened && <Price quote={ready} />}
      {opening.status === "sending" && (
        <p className="network__status" role="status">
          Sending your request…
        </p>
      )}

      {opening.status === "pending" &&
        (opening.slow ? (
          <div className="route-card__note">
            <p>Still processing. The payment is taking longer than usual.</p>
            <button type="button" className="button button--secondary button--small" onClick={onRecheck}>
              Check again
            </button>
          </div>
        ) : (
          <p className="route-card__note" role="status">
            <span className="spinner" aria-hidden="true" /> Route requested. Paying {formatAmount(opening.accepted.cost)} cash…
          </p>
        ))}
      {charged !== null && agreedPrice !== null && charged !== agreedPrice && (
        <p className="route-card__note">
          The price changed to {formatAmount(charged)} cash because another route was opened at {from} at the same time.
        </p>
      )}
      {opened && (
        <div className="new-route__accepted" role="status">
          <p>
            Route {from} → {to} is open.
          </p>
          <p className="detail-section__links">
            <Link to={paths.network}>See your routes</Link>
            <button type="button" className="button button--secondary button--small" onClick={onAnother}>
              Choose another destination
            </button>
          </p>
        </div>
      )}
      {settled && !opened && <p className="route-card__note route-card__note--bad">{cancelReasonText(settled.route.cancelReason, "route")}</p>}
      {opening.status === "error" && (
        <p className="network__error" role="alert">
          {errorMessage(opening.error)}
        </p>
      )}

      {ready &&
        !busy &&
        !opened &&
        (confirming ? (
          <div className="route-card__confirm" role="group" aria-label="Confirm the new route">
            <p>
              Open {from} → {to} for {formatAmount(ready.price)} cash?
            </p>
            <button
              type="button"
              className="button button--primary button--small"
              onClick={() => {
                setConfirming(false);
                setAgreedPrice(ready.price);
                onOpen();
              }}
            >
              Yes, open it
            </button>
            <button type="button" className="button button--secondary button--small" autoFocus onClick={() => setConfirming(false)}>
              Not now
            </button>
          </div>
        ) : (
          <div className="route-card__actions">
            <button type="button" className="button button--primary" onClick={() => setConfirming(true)}>
              {opening.status === "settled" ? "Try again" : "Open route"}
            </button>
          </div>
        ))}
    </section>
  );
}
