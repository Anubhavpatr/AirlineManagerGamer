import { FormEvent, KeyboardEvent, MouseEvent, useId, useMemo, useRef, useState } from "react";
import {
  addDeparture,
  blockSegments,
  blockText,
  DAY_MINUTES,
  DAY_NAMES,
  DAY_SHORT,
  durationText,
  fillWeek,
  HOUR_MINUTES,
  minuteOfWeek,
  overlapping,
  removeDeparture,
  SLOT_MINUTES,
  snapToSlot,
  sortDepartures,
  utilisation,
  weekMinuteText
} from "../model/schedule";
import { UtilisationMeter } from "./UtilisationMeter";

interface Props {
  /** e.g. "DXB → LHR". */
  routeLabel: string;
  initial: readonly number[];
  roundTripMinutes: number;
  /** Resolves to an error in plain words, or null on success (the page closes the editor). */
  onSave: (departures: number[]) => Promise<string | null>;
  onCancel: () => void;
}

const HOURS = Array.from({ length: 24 }, (_, h) => h);
const DAYS = DAY_NAMES.map((_, d) => d);
const pct = (minutes: number) => `${(minutes / DAY_MINUTES) * 100}%`;

/**
 * The weekly calendar of one aircraft: 7 day columns × 24 hours, one block per round trip. The
 * rules (snapping, overlap, fill, utilisation) live in `model/schedule.ts`; this only draws them
 * and keeps the draft until it is saved. The server checks the week again on save.
 */
export function ScheduleEditor({ routeLabel, initial, roundTripMinutes, onSave, onCancel }: Props) {
  const id = useId();
  const [draft, setDraft] = useState<number[]>(() => sortDepartures(initial));
  const [feedback, setFeedback] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const [cursor, setCursor] = useState({ day: 0, hour: 0 });
  const [formDay, setFormDay] = useState(0);
  const [formTime, setFormTime] = useState("06:00");
  const grid = useRef<HTMLDivElement>(null);

  const clashing = useMemo(() => overlapping(draft, roundTripMinutes), [draft, roundTripMinutes]);
  const changed = draft.join() !== sortDepartures(initial).join();
  const emptyReason = draft.length === 0 ? "Add at least one departure to save the week." : null;
  const canSave = !sending && changed && emptyReason === null;
  const hintId = `${id}-hint`;
  const reasonId = `${id}-reason`;

  function add(minute: number) {
    setError(null);
    const result = addDeparture(draft, minute, roundTripMinutes);
    if (result.ok) {
      setDraft(result.departures);
      const at = result.departures.find((d) => !draft.includes(d))!;
      setFeedback(`Departure added: ${blockText(at, roundTripMinutes)}.`);
    } else {
      setFeedback(
        `A departure at ${weekMinuteText(snapToSlot(minute))} would overlap the round trip ${blockText(result.clashes[0]!, roundTripMinutes)}.`
      );
    }
  }

  function remove(departure: number) {
    setError(null);
    setDraft((d) => removeDeparture(d, departure));
    setFeedback(`Departure removed: ${blockText(departure, roundTripMinutes)}.`);
  }

  function clickCell(event: MouseEvent<HTMLButtonElement>, day: number, hour: number) {
    setCursor({ day, hour });
    // A pointer click lands on the quarter it hit; Enter / Space (detail 0) on the full hour.
    let quarter = 0;
    if (event.detail > 0) {
      const box = event.currentTarget.getBoundingClientRect();
      if (box.height > 0) quarter = Math.min(3, Math.max(0, Math.floor(((event.clientY - box.top) / box.height) * 4)));
    }
    add(minuteOfWeek(day, hour * HOUR_MINUTES + quarter * SLOT_MINUTES));
  }

  function moveCursor(event: KeyboardEvent<HTMLButtonElement>) {
    const moves: Record<string, [number, number]> = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0] };
    const move = moves[event.key];
    let next = cursor;
    if (move) next = { day: (cursor.day + move[0] + 7) % 7, hour: (cursor.hour + move[1] + 24) % 24 };
    else if (event.key === "Home") next = { ...cursor, hour: 0 };
    else if (event.key === "End") next = { ...cursor, hour: 23 };
    else return;
    event.preventDefault();
    setCursor(next);
    grid.current?.querySelector<HTMLButtonElement>(`[data-cell="${next.day}-${next.hour}"]`)?.focus();
  }

  function addFromForm(event: FormEvent) {
    event.preventDefault();
    const match = /^(\d{1,2}):(\d{2})/.exec(formTime);
    if (!match) return setFeedback("Enter a time such as 06:15.");
    add(minuteOfWeek(formDay, Number(match[1]) * HOUR_MINUTES + Number(match[2])));
  }

  async function save() {
    if (!canSave) return;
    setSending(true);
    setError(null);
    const message = await onSave(draft);
    if (message) {
      setSending(false);
      setError(message);
    }
  }

  return (
    <div className="schedule">
      <p id={hintId} className="schedule__hint">
        One round trip on {routeLabel} takes <strong>{durationText(roundTripMinutes)}</strong>. Choose an hour to add a departure (snapped to 15
        minutes; arrow keys move between hours), choose a block to remove it.
      </p>

      <UtilisationMeter fraction={utilisation(draft.length, roundTripMinutes)} />
      <p className="schedule__count">
        {draft.length} departure{draft.length === 1 ? "" : "s"} a week
      </p>

      <div className="schedule__week" ref={grid} aria-describedby={hintId}>
        {DAYS.map((day) => (
          <div key={day} className="schedule__day" role="group" aria-label={DAY_NAMES[day]}>
            <div className="schedule__day-name" aria-hidden="true">
              {DAY_SHORT[day]}
            </div>
            <div className="schedule__column">
              {HOURS.map((hour) => (
                <button
                  key={hour}
                  type="button"
                  className="schedule__cell"
                  data-cell={`${day}-${hour}`}
                  tabIndex={cursor.day === day && cursor.hour === hour ? 0 : -1}
                  aria-label={`Add departure ${DAY_NAMES[day]} ${String(hour).padStart(2, "0")}:00`}
                  disabled={sending}
                  onClick={(e) => clickCell(e, day, hour)}
                  onKeyDown={moveCursor}
                >
                  {day === 0 && hour % 6 === 0 && <span className="schedule__hour">{String(hour).padStart(2, "0")}</span>}
                </button>
              ))}
              {draft.flatMap((departure) =>
                blockSegments(departure, roundTripMinutes)
                  .filter((s) => s.day === day)
                  .map((s) => {
                    const classes = [
                      "schedule__block",
                      clashing.has(departure) ? "schedule__block--clash" : "",
                      s.isStart ? "" : "schedule__block--continued",
                      s.isEnd ? "" : "schedule__block--continues"
                    ].filter(Boolean);
                    return (
                      <button
                        key={`${departure}-${s.day}-${s.start}`}
                        type="button"
                        className={classes.join(" ")}
                        style={{ top: pct(s.start), height: pct(s.end - s.start) }}
                        data-departure={departure}
                        // Only the block's first part is a tab stop and named; the rest is the same block.
                        tabIndex={s.isStart ? 0 : -1}
                        aria-hidden={s.isStart ? undefined : true}
                        aria-label={s.isStart ? `Remove departure ${blockText(departure, roundTripMinutes)}` : undefined}
                        disabled={sending}
                        onClick={() => remove(departure)}
                      >
                        {s.isStart && <span className="schedule__block-time">{weekMinuteText(departure, true).slice(4)}</span>}
                      </button>
                    );
                  })
              )}
            </div>
          </div>
        ))}
      </div>

      <form className="schedule__add" onSubmit={addFromForm} noValidate>
        <div className="field">
          <label htmlFor={`${id}-day`}>Day</label>
          <select id={`${id}-day`} className="select" value={formDay} onChange={(e) => setFormDay(Number(e.target.value))} disabled={sending}>
            {DAYS.map((d) => (
              <option key={d} value={d}>
                {DAY_NAMES[d]}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={`${id}-time`}>Departure time</label>
          <input
            id={`${id}-time`}
            className="select"
            type="time"
            step={SLOT_MINUTES * 60}
            value={formTime}
            onChange={(e) => setFormTime(e.target.value)}
            disabled={sending}
          />
        </div>
        <button type="submit" className="button button--secondary" disabled={sending}>
          Add departure
        </button>
      </form>

      <p className="schedule__feedback" role="status">
        {feedback}
      </p>
      {clashing.size > 0 && (
        <p className="route-card__note route-card__note--bad" role="alert">
          Some round trips overlap (marked in red). Remove one of them; the server will refuse an overlapping week.
        </p>
      )}
      {error && (
        <p className="route-card__note route-card__note--bad" role="alert">
          {error}
        </p>
      )}

      <div className="schedule__actions">
        <button
          type="button"
          className="button button--secondary"
          disabled={sending}
          onClick={() => {
            setError(null);
            const filled = fillWeek(roundTripMinutes);
            setDraft(filled);
            setFeedback(`The week is filled: ${filled.length} round trips back to back from Monday 00:00.`);
          }}
        >
          Fill the week
        </button>
        <button
          type="button"
          className="button button--secondary"
          disabled={sending || draft.length === 0}
          onClick={() => {
            setDraft([]);
            setFeedback("Every departure removed.");
          }}
        >
          Clear
        </button>
        <span className="schedule__spacer" />
        <button type="button" className="button button--secondary" onClick={onCancel} disabled={sending}>
          Cancel
        </button>
        <button type="button" className="button button--primary" disabled={!canSave} aria-describedby={emptyReason ? reasonId : undefined} onClick={save}>
          {sending ? "Saving…" : "Save schedule"}
        </button>
      </div>
      {emptyReason && (
        <p id={reasonId} className="aircraft-card__reasons">
          {emptyReason}
        </p>
      )}
    </div>
  );
}
