import { FormEvent, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { formatAmount } from "../../../shared/lib/format";
import { NETWORK_ERRORS, OpenRouteAccepted, OpenRouteRequest } from "../api/networkApi";
import { Airport } from "../api/worldApi";
import { errorMessage } from "../model/messages";
import { AirportSearch } from "../model/useAirportSearch";
import { OpenResult } from "../model/useNetwork";
import { AirportPicker } from "./AirportPicker";

interface Props {
  fromSearch: AirportSearch;
  toSearch: AirportSearch;
  onSubmit: (request: OpenRouteRequest) => Promise<OpenResult>;
}

const FROM_ID = "route-from";
const TO_ID = "route-to";
const SAME_AIRPORT = "Origin and destination must be two different airports.";

/** The rule the server enforces too; checked here so the player hears it before sending. */
export function validateRoute(from: Airport | null, to: Airport | null): { from: string | null; to: string | null } {
  return {
    from: from ? null : "Choose an origin airport.",
    to: !to ? "Choose a destination airport." : from && from.iata === to.iata ? SAME_AIRPORT : null
  };
}

/** Pick two airports and request the route. The cost is the server's, shown only once it answers. */
export function NewRouteForm({ fromSearch, toSearch, onSubmit }: Props) {
  const [from, setFrom] = useState<Airport | null>(null);
  const [to, setTo] = useState<Airport | null>(null);
  const [submitted, setSubmitted] = useState(false);
  const [sending, setSending] = useState(false);
  const [serverError, setServerError] = useState<ApiError | null>(null);
  const [accepted, setAccepted] = useState<(OpenRouteAccepted & OpenRouteRequest) | null>(null);

  const errors = validateRoute(from, to);
  const serverOnTo = serverError?.code === NETWORK_ERRORS.sameAirport;
  const fromError = submitted ? errors.from : null;
  const toError = (submitted ? errors.to : null) ?? (serverOnTo && serverError ? errorMessage(serverError) : null);
  const formError = serverError && !serverOnTo ? serverError : null;

  function choose(setter: (a: Airport | null) => void) {
    return (airport: Airport | null) => {
      setter(airport);
      setServerError(null);
      setAccepted(null);
    };
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSubmitted(true);
    if (errors.from || !from) return document.getElementById(FROM_ID)?.focus();
    if (errors.to || !to) return document.getElementById(TO_ID)?.focus();

    const request = { from: from.iata, to: to.iata };
    setSending(true);
    setServerError(null);
    const result = await onSubmit(request);
    setSending(false);
    if (result.ok) {
      setAccepted({ ...result.accepted, ...request });
      setFrom(null);
      setTo(null);
      setSubmitted(false);
    } else {
      setServerError(result.error);
    }
  }

  return (
    <form className="new-route" onSubmit={submit} noValidate aria-busy={sending} aria-labelledby="new-route-title">
      <h2 id="new-route-title" className="network__section-title">
        New route
      </h2>
      <div className="new-route__pickers">
        <AirportPicker
          id={FROM_ID}
          label="From"
          selected={from}
          onSelect={choose(setFrom)}
          search={fromSearch}
          exclude={to ? { iata: to.iata, reason: "already the destination" } : null}
          error={fromError}
          disabled={sending}
        />
        <span className="new-route__arrow" aria-hidden="true">
          →
        </span>
        <AirportPicker
          id={TO_ID}
          label="To"
          selected={to}
          onSelect={choose(setTo)}
          search={toSearch}
          exclude={from ? { iata: from.iata, reason: "already the origin" } : null}
          error={toError}
          disabled={sending}
        />
      </div>

      <p className="field__hint">The opening cost is set by the server and paid in cash once the route is requested.</p>

      {formError && (
        <p className="network__error" role="alert">
          {errorMessage(formError)} <code className="error-code">{formError.code}</code>
        </p>
      )}
      {accepted && (
        <p className="new-route__accepted" role="status">
          Route {accepted.from} → {accepted.to} requested. Opening cost: {formatAmount(accepted.cost)} cash. It becomes active once the
          payment goes through.
        </p>
      )}

      <div className="new-route__actions">
        <button type="submit" className="button button--primary" disabled={sending}>
          {sending ? "Requesting…" : "Open route"}
        </button>
      </div>
    </form>
  );
}
