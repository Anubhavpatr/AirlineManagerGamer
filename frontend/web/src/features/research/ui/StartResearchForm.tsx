import { useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { ResearchItem } from "../api/researchApi";
import { effectsText } from "../model/effects";
import { durationText } from "../model/time";
import { costText } from "./ResearchItemCard";

interface Props {
  item: ResearchItem;
  /** The R$ balance, or null when unknown. */
  balance: number | null;
  /** Resolves to an error message, or null when the start was accepted. */
  onConfirm: () => Promise<string | null>;
  onCancel: () => void;
}

/** The confirm step of a start: it costs research dollars. */
export function StartResearchForm({ item, balance, onConfirm, onCancel }: Props) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <div className="research-confirm">
      <p>
        {item.cost === 0 ? `Start ${item.name}? It is free.` : `Pay ${formatAmount(item.cost)} R$ to start ${item.name}?`} It takes {durationText(item.durationSeconds)}{" "}
        (real time). Only one research runs at a time.
      </p>
      <ul className="research-item__effects">
        {effectsText(item.effects).map((text) => (
          <li key={text}>{text}</li>
        ))}
      </ul>
      {balance !== null && item.cost > 0 && (
        <p className="field__hint">
          Your balance: {formatAmount(balance)} R$, {formatAmount(Math.max(0, balance - item.cost))} R$ left after.
        </p>
      )}
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <div className="sell-form__actions">
        <button
          type="button"
          className="button button--primary"
          disabled={busy}
          onClick={async () => {
            setBusy(true);
            setError(null);
            const message = await onConfirm();
            setBusy(false);
            if (message) setError(message);
          }}
        >
          {busy ? "Starting…" : `Start for ${costText(item.cost)}`}
        </button>
        <button type="button" className="button button--secondary" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </div>
  );
}
