import { FormEvent, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Aircraft } from "../api/fleetApi";
import { ageBandText } from "../model/messages";
import { SaleQuoteState } from "../model/useSaleQuote";

interface Props {
  aircraft: Aircraft;
  quote: SaleQuoteState;
  onRetryQuote: () => void;
  /**
   * Sells for at least `minValue`. Resolves to a message in plain words when it did not sell (the
   * page re-quotes on `fleet.sale_value_changed` first), or null on success (the page closes the form).
   */
  onSell: (minValue: number) => Promise<string | null>;
  onCancel: () => void;
}

/** The quote (value, parts value, age band, wear) and a confirm button that sells for exactly the value shown. */
export function SellForm({ aircraft, quote, onRetryQuote, onSell, onCancel }: Props) {
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (quote.status === "loading") {
    return (
      <p className="network__status" role="status">
        <span className="spinner" aria-hidden="true" /> Getting a price…
      </p>
    );
  }
  if (quote.status === "error") {
    return (
      <div className="sell-form">
        <p className="route-card__note route-card__note--bad" role="alert">
          {quote.message}
        </p>
        <div className="sell-form__actions">
          <button type="button" className="button button--secondary" onClick={onCancel}>
            Cancel
          </button>
          <button type="button" className="button button--primary" onClick={onRetryQuote}>
            Try again
          </button>
        </div>
      </div>
    );
  }

  const { value, partsValue, ageBand, wear } = quote.quote;
  const busy = sending || quote.refreshing;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    setSending(true);
    setError(null);
    const message = await onSell(value);
    if (message) {
      setSending(false);
      setError(message);
    }
  }

  return (
    <form className="sell-form" onSubmit={submit} noValidate>
      <p className="buy-form__summary">
        The market buys {aircraft.registration || aircraft.modelName} now for <strong>{formatAmount(value)} cash</strong>.
      </p>
      <dl className="route-card__facts sell-form__facts">
        <div>
          <dt>Sale value</dt>
          <dd>{formatAmount(value)} cash</dd>
        </div>
        <div>
          <dt>Parts value (the floor)</dt>
          <dd>{formatAmount(partsValue)} cash</dd>
        </div>
        <div>
          <dt>Age</dt>
          <dd>{ageBandText(ageBand)}</dd>
        </div>
        <div>
          <dt>Wear</dt>
          <dd>{Math.round(wear)}%</dd>
        </div>
      </dl>
      <p className="sell-form__hint">Selling cannot be undone. The cash reaches your wallet shortly after.</p>
      {error && (
        <p className="route-card__note route-card__note--bad" role="alert">
          {error}
        </p>
      )}
      <div className="sell-form__actions">
        <button type="button" className="button button--secondary" onClick={onCancel} disabled={sending}>
          Keep it
        </button>
        <button type="submit" className="button button--primary" disabled={busy}>
          {sending ? "Selling…" : `Sell for ${formatAmount(value)} cash`}
        </button>
      </div>
    </form>
  );
}
