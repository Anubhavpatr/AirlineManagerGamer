import { FormEvent } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { useWakeAt } from "../../fleet/model/useClock";
import { Fares, SEAT_CLASSES } from "../api/operationsApi";
import { CLASS_LABELS, cooldownText, draftErrors, FareDraft, fareBounds, faresChangeable, faresOf, GameClockReading, gameNowAt, realTimeOf, sameFares } from "../model/fares";

interface Props {
  routeId: string;
  fares: Fares;
  referenceFares: Fares;
  faresChangeableAt: string | null;
  gameClock: GameClockReading | null;
  draft: FareDraft;
  onDraftChange: (draft: FareDraft) => void;
  saving: boolean;
  /** The server's rejection of the last save, in plain words. */
  error: string | null;
  onSave: (fares: Fares) => void;
}

/**
 * One whole-cash input per class, bounded to ref / 2 .. 2 × ref, and Save. While the fares are
 * locked after a change, the inputs stay editable (for a simulation) but Save is disabled and the
 * next possible change is shown in game time; the form re-enables itself the moment game time
 * reaches it (one timer, no reads).
 */
export function FaresForm({ routeId, fares, referenceFares, faresChangeableAt, gameClock, draft, onDraftChange, saving, error, onSave }: Props) {
  const realNow = useWakeAt(realTimeOf(gameClock, faresChangeableAt));
  const changeable = faresChangeable(faresChangeableAt, gameNowAt(gameClock, realNow));
  const errors = draftErrors(draft, referenceFares);
  const next = faresOf(draft, referenceFares);
  const unchanged = next !== null && sameFares(next, fares);
  const cooldownId = `fares-cooldown-${routeId}`;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (next && changeable && !unchanged && !saving) onSave(next);
  }

  return (
    <form className="fares-form" onSubmit={submit} aria-label="Fares">
      <div className="fares-form__inputs">
        {SEAT_CLASSES.map((c) => {
          const { min, max } = fareBounds(referenceFares[c]);
          const id = `fare-${routeId}-${c}`;
          const hintId = `${id}-hint`;
          const errorId = `${id}-error`;
          return (
            <div className="field" key={c}>
              <label htmlFor={id}>{CLASS_LABELS[c]} fare</label>
              <input
                id={id}
                type="number"
                inputMode="numeric"
                min={min}
                max={max}
                step={1}
                value={draft[c]}
                aria-invalid={errors[c] ? true : undefined}
                aria-describedby={errors[c] ? `${hintId} ${errorId}` : hintId}
                onChange={(e) => onDraftChange({ ...draft, [c]: e.target.value })}
              />
              <p id={hintId} className="field__hint">
                {formatAmount(min)} – {formatAmount(max)} · reference {formatAmount(referenceFares[c])}
              </p>
              {errors[c] && (
                <p id={errorId} className="field__error">
                  {errors[c]}
                </p>
              )}
            </div>
          );
        })}
      </div>
      {faresChangeableAt !== null && !changeable && (
        <p id={cooldownId} className="route-card__note" role="status">
          {cooldownText(faresChangeableAt)}
        </p>
      )}
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}
      <div className="route-card__actions">
        <button
          type="submit"
          className="button button--primary button--small"
          disabled={!next || !changeable || unchanged || saving}
          aria-describedby={!changeable && faresChangeableAt !== null ? cooldownId : undefined}
        >
          {saving ? "Saving…" : "Save fares"}
        </button>
      </div>
      <p className="field__hint">New fares apply from the next game day.</p>
    </form>
  );
}
