import { FormEvent, useId, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { formatAmount } from "../../../shared/lib/format";
import { AircraftModel, CabinLayout, FLEET_ERRORS } from "../api/fleetApi";
import { cabinProblem, defaultCabin } from "../model/cabinRules";
import { cargoText, isFreighter, NO_CABIN } from "../model/freighter";
import { errorMessage, lockedModelText } from "../model/messages";
import { discountPercentText, QUANTITY_MAX, QUANTITY_MIN, quantityError, quantityOf, usesOrder } from "../model/orders";
import { useOrderQuote } from "../model/useOrderQuote";
import { CabinSliders } from "./CabinSliders";

/** What the page answers to a submit: a single purchase or an order. */
export type BuySubmitResult = { ok: true } | { ok: false; error: ApiError };

interface Props {
  model: AircraftModel;
  /** `quantity` 1 is a single purchase (`POST /fleet/aircraft`); more is an order (round 11). */
  onSubmit: (cabin: CabinLayout, quantity: number) => Promise<BuySubmitResult>;
  onCancel: () => void;
  /** The research that unlocks the model, by name, for the server's `fleet.model_locked` (round 8). */
  lockedResearchName?: string | null;
  /** Debounce of the quote read; tests shorten it. */
  quoteDebounceMs?: number;
}

/**
 * Seats and the number of aircraft (1..10), then the order. From 2 aircraft the server's quote shows
 * the multiple-purchase discount, the unit price, the total and the cap. The prices are the server's;
 * they are paid through the wallet. A freighter (round 13) has no seats to choose: it is ordered with zeros.
 */
export function BuyForm({ model, onSubmit, onCancel, lockedResearchName = null, quoteDebounceMs }: Props) {
  const freighter = isFreighter(model);
  const ids = { quantity: useId(), hint: useId(), error: useId() };
  const [cabin, setCabin] = useState<CabinLayout>(() => (freighter ? NO_CABIN : defaultCabin(model)));
  const [quantityText, setQuantityText] = useState("1");
  const [sending, setSending] = useState(false);
  const [cabinError, setCabinError] = useState<string | null>(null);
  const [quantityServerError, setQuantityServerError] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const problem = freighter ? null : cabinProblem(cabin, model);
  const quantity = quantityOf(quantityText);
  const quantityProblem = quantityError(quantityText);
  const quote = useOrderQuote(model.modelId, quantity, quoteDebounceMs);
  const order = quantity !== null && usesOrder(quantity);
  const quoteReady = !order || quote.status === "ready";

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (problem || quantity === null || !quoteReady || sending) return;
    setSending(true);
    setCabinError(null);
    setQuantityServerError(null);
    setFormError(null);
    const result = await onSubmit(cabin, quantity);
    if (result.ok) return; // the page closes the form
    setSending(false);
    if (result.error.code === FLEET_ERRORS.invalidCabin && !freighter) setCabinError(errorMessage(result.error));
    else if (result.error.code === FLEET_ERRORS.invalidQuantity) setQuantityServerError(errorMessage(result.error));
    else if (result.error.code === FLEET_ERRORS.modelLocked) setFormError(lockedModelText(lockedResearchName));
    else setFormError(errorMessage(result.error));
  }

  const quantityMessage = quantityProblem ?? quantityServerError ?? (quote.status === "error" && quote.code === FLEET_ERRORS.invalidQuantity ? quote.message : null);
  const buttonText = sending
    ? "Ordering…"
    : !order
      ? `Buy for ${formatAmount(model.price)} cash`
      : quote.status === "ready"
        ? `Order ${quote.quote.quantity} for ${formatAmount(quote.quote.total)} cash`
        : `Order ${quantity} aircraft`;

  return (
    <form className="buy-form" onSubmit={submit} noValidate>
      <p className="buy-form__summary">
        {model.maker} {model.name} · {formatAmount(model.rangeKm)} km range · <strong>{formatAmount(model.price)} cash</strong>
      </p>
      {freighter ? (
        <p data-testid="buy-cargo">
          Freighter: carries <strong>{cargoText(model)}</strong> of cargo and no passengers, so there are no seats to choose.
        </p>
      ) : (
        <CabinSliders
          limits={model}
          value={cabin}
          disabled={sending}
          serverError={cabinError}
          onChange={(next) => {
            setCabin(next);
            setCabinError(null);
          }}
        />
      )}
      <div className="buy-form__quantity">
        <div className="field">
          <label htmlFor={ids.quantity}>Number of aircraft</label>
          <input
            id={ids.quantity}
            type="number"
            inputMode="numeric"
            min={QUANTITY_MIN}
            max={QUANTITY_MAX}
            step={1}
            value={quantityText}
            disabled={sending}
            aria-invalid={quantityMessage !== null}
            aria-describedby={quantityMessage ? `${ids.hint} ${ids.error}` : ids.hint}
            onChange={(e) => {
              setQuantityText(e.target.value);
              setQuantityServerError(null);
            }}
          />
        </div>
        <p id={ids.hint} className="field__hint">
          {QUANTITY_MIN} to {QUANTITY_MAX}{freighter ? "" : ", all with the same seats"}. Order 2 or more to get a discount.
        </p>
      </div>
      {quantityMessage && (
        <p id={ids.error} className="field__error">
          {quantityMessage}
        </p>
      )}
      {order && quote.status === "loading" && (
        <p className="network__status" role="status">
          <span className="spinner" aria-hidden="true" /> Getting a quote…
        </p>
      )}
      {order && quote.status === "error" && quote.code !== FLEET_ERRORS.invalidQuantity && (
        <p className="network__error" role="alert">
          {quote.code === FLEET_ERRORS.modelLocked ? lockedModelText(lockedResearchName) : quote.message}
        </p>
      )}
      {order && quote.status === "ready" && (
        <dl className="buy-form__quote" data-testid="order-quote" aria-live="polite">
          <dt>Discount</dt>
          <dd>{discountPercentText(quote.quote.discountBp)}</dd>
          <dt>Price per aircraft</dt>
          <dd>{formatAmount(quote.quote.unitPrice)} cash</dd>
          <dt>Total</dt>
          <dd>{formatAmount(quote.quote.total)} cash</dd>
          <dt>Your discount cap</dt>
          <dd>{discountPercentText(quote.quote.capBp)}</dd>
        </dl>
      )}
      {formError && (
        <p className="network__error" role="alert">
          {formError}
        </p>
      )}
      <p className="field__hint">
        {order
          ? "The total is taken from your cash once the order is confirmed. The aircraft are then built one by one and delivered to your hub."
          : "The price is taken from your cash once the order is confirmed. The aircraft arrives as soon as it is paid."}
      </p>
      <div className="profile__actions">
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className="button button--primary" disabled={problem !== null || quantity === null || !quoteReady || sending}>
          {buttonText}
        </button>
      </div>
    </form>
  );
}
