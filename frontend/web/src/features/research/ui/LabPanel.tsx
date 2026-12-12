import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { conversionCancelText, errorMessage } from "../model/messages";
import { expectedCash, isConversionSettled, labDraftError, rateText } from "../model/lab";
import { UseLab } from "../model/useLab";

interface Props {
  lab: UseLab;
  /** The R$ balance, or null when unknown. */
  balance: number | null;
}

/** The Lab: today's rate and range, one conversion a game day, the expected cash as you type. */
export function LabPanel({ lab, balance }: Props) {
  const id = useId();
  const [text, setText] = useState("");
  const [error, setError] = useState<string | null>(null);
  const { state, conversion } = lab;

  if (state.status === "loading") {
    return (
      <p className="network__status" role="status">
        Loading the Lab…
      </p>
    );
  }
  if (state.status === "error") {
    return (
      <div className="network__status">
        <p className="network__error" role="alert">
          {errorMessage(state.error)}
        </p>
        <button type="button" className="button button--secondary button--small" onClick={state.reload}>
          Try again
        </button>
      </div>
    );
  }

  const terms = state.lab;
  const draftError = labDraftError(text, terms, balance);
  const rp = Number(text);
  const preview = Number.isInteger(rp) && rp > 0 ? expectedCash(rp, terms.ratePerMille) : null;
  const pending = conversion !== null && !isConversionSettled(conversion.conversion.status);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (draftError || pending) return;
    setError(null);
    const failure = await lab.convert(rp);
    if (failure) setError(errorMessage(failure));
    else setText("");
  }

  return (
    <div className="lab">
      <dl className="route-card__facts">
        <div>
          <dt>Today's rate</dt>
          <dd>
            {formatAmount(terms.ratePerMille)} cash per 1,000 R$ ({rateText(terms.ratePerMille)})
          </dd>
        </div>
        <div>
          <dt>Range</dt>
          <dd>
            {formatAmount(terms.minRp)} to {formatAmount(terms.maxRp)} R$
          </dd>
        </div>
        <div>
          <dt>Today</dt>
          <dd>{terms.convertedToday ? "Already converted (one conversion a game day)" : "Not converted yet"}</dd>
        </div>
      </dl>

      {conversion && (
        <div className="lab__conversion">
          {!isConversionSettled(conversion.conversion.status) &&
            (conversion.slow ? (
              <div className="route-card__note">
                <p>Still processing. The conversion is taking longer than usual.</p>
                <button type="button" className="button button--secondary button--small" onClick={lab.recheck}>
                  Check again
                </button>
              </div>
            ) : (
              <p className="route-card__note" role="status">
                <span className="spinner" aria-hidden="true" /> Converting {formatAmount(conversion.conversion.rp)} R$ into about {formatAmount(conversion.expectedCash)} cash…
              </p>
            ))}
          {conversion.conversion.status === "COMPLETED" && (
            <p className="route-card__note" role="status">
              Converted {formatAmount(conversion.conversion.rp)} R$ into {formatAmount(conversion.conversion.cash ?? conversion.expectedCash)} cash.
            </p>
          )}
          {conversion.conversion.status === "CANCELLED" && (
            <p className="route-card__note route-card__note--bad" role="alert">
              {conversionCancelText(conversion.conversion.cancelReason)}
            </p>
          )}
        </div>
      )}

      <form className="lab__form" onSubmit={submit} noValidate>
        <div className="field">
          <label htmlFor={`${id}-rp`}>Research dollars to convert</label>
          <input
            id={`${id}-rp`}
            type="number"
            inputMode="numeric"
            min={terms.minRp}
            max={terms.maxRp}
            step={1}
            value={text}
            disabled={terms.convertedToday}
            aria-invalid={text !== "" && draftError !== null}
            aria-describedby={`${id}-hint`}
            onChange={(e) => setText(e.target.value)}
          />
          <p id={`${id}-hint`} className="field__hint" aria-live="polite">
            {text !== "" && draftError ? draftError : preview !== null ? `You get ${formatAmount(preview)} cash.` : `Between ${formatAmount(terms.minRp)} and ${formatAmount(terms.maxRp)} R$.`}
          </p>
        </div>
        {terms.convertedToday && !conversion && <p className="field__hint">You already converted research dollars today. The Lab opens again tomorrow (game time).</p>}
        {error && (
          <p className="network__error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" className="button button--primary button--small" disabled={draftError !== null || pending || lab.converting}>
          {lab.converting ? "Converting…" : preview !== null && draftError === null ? `Convert for ${formatAmount(preview)} cash` : "Convert"}
        </button>
      </form>
    </div>
  );
}
