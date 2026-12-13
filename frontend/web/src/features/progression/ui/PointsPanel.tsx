import { FormEvent, useId, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { Dialog } from "../../../shared/ui/Dialog";
import { CHARACTERISTIC_LABELS } from "../../operations/model/characteristics";
import { Allocation, CharacteristicPoints, POINT_CHARACTERISTICS, PointCharacteristic } from "../api/progressionApi";
import { allocationError, capShare, maxAllocatable } from "../model/points";

interface Props {
  points: CharacteristicPoints;
  allocating: boolean;
  /** The server's rejection in words, or null. */
  error: string | null;
  /** Called once the player confirmed; resolves true when allocated. */
  onAllocate: (allocation: Allocation) => Promise<boolean>;
}

/**
 * Research points: the unallocated pool, the five characteristics with their totals against the cap,
 * and an allocate form (steps of 10) behind a confirm dialog that says it is final. Props only.
 */
export function PointsPanel({ points, allocating, error, onAllocate }: Props) {
  const ids = { characteristic: useId(), points: useId(), hint: useId(), error: useId() };
  const [characteristic, setCharacteristic] = useState<PointCharacteristic>("VALUE_FOR_MONEY");
  const [amount, setAmount] = useState(String(points.step));
  const [touched, setTouched] = useState(false);
  const [confirming, setConfirming] = useState<Allocation | null>(null);

  const most = maxAllocatable(points, characteristic);
  const draftError = allocationError(amount, points, characteristic);
  const shownError = touched ? draftError : null;

  function submit(event: FormEvent) {
    event.preventDefault();
    setTouched(true);
    if (draftError) return;
    setConfirming({ characteristic, points: Number(amount.trim()) });
  }

  async function confirm() {
    if (!confirming) return;
    const done = await onAllocate(confirming);
    setConfirming(null);
    if (done) {
      setTouched(false);
      setAmount(String(points.step));
    }
  }

  return (
    <div className="points">
      <p className="points__pool">
        Unallocated: <strong data-testid="points-unallocated">{formatAmount(points.unallocated)}</strong> research points
      </p>
      <table className="results-table points__table">
        <caption className="visually-hidden">Research points per characteristic, cap {points.capPerCharacteristic}</caption>
        <thead>
          <tr>
            <th scope="col">Characteristic</th>
            <th scope="col">Allocated</th>
            <th scope="col">
              <span className="visually-hidden">Share of the cap</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {POINT_CHARACTERISTICS.map((c) => {
            const total = points.allocated[c];
            return (
              <tr key={c} data-testid={`points-${c}`}>
                <th scope="row">{CHARACTERISTIC_LABELS[c]}</th>
                <td>
                  {total} / {points.capPerCharacteristic}
                </td>
                <td>
                  <meter className="points__meter" min={0} max={points.capPerCharacteristic} value={total} aria-label={`${CHARACTERISTIC_LABELS[c]}: ${total} of ${points.capPerCharacteristic} points`}>
                    {Math.round(capShare(total, points.capPerCharacteristic) * 100)} %
                  </meter>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>

      <form className="points__form" onSubmit={submit} noValidate>
        <div className="field">
          <label htmlFor={ids.characteristic}>Characteristic</label>
          <select id={ids.characteristic} className="select" value={characteristic} onChange={(e) => setCharacteristic(e.target.value as PointCharacteristic)}>
            {POINT_CHARACTERISTICS.map((c) => (
              <option key={c} value={c}>
                {CHARACTERISTIC_LABELS[c]}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor={ids.points}>Points to allocate</label>
          <input
            id={ids.points}
            type="number"
            inputMode="numeric"
            min={points.step}
            max={Math.max(points.step, most)}
            step={points.step}
            value={amount}
            aria-invalid={shownError !== null}
            aria-describedby={shownError ? `${ids.hint} ${ids.error}` : ids.hint}
            onChange={(e) => {
              setAmount(e.target.value);
              setTouched(true);
            }}
          />
          <p id={ids.hint} className="field__hint">
            Steps of {points.step}; up to {most} now.
          </p>
          {shownError && (
            <p id={ids.error} className="field__error">
              {shownError}
            </p>
          )}
        </div>
        <button type="submit" className="button button--primary" disabled={allocating || most === 0}>
          Allocate…
        </button>
      </form>
      {most === 0 && <p className="network__empty">{points.unallocated < points.step ? "No points to allocate. Completed research adds points to the pool." : "This characteristic has reached its cap."}</p>}
      {error && (
        <p className="network__error" role="alert">
          {error}
        </p>
      )}

      {confirming && (
        <Dialog title="Allocate research points" onClose={() => setConfirming(null)}>
          <p>
            Allocate <strong>{confirming.points}</strong> research points to <strong>{CHARACTERISTIC_LABELS[confirming.characteristic]}</strong>?
          </p>
          <p className="points__final">This is final: allocated points cannot be taken back.</p>
          <div className="detail-section__links">
            <button type="button" className="button button--primary" disabled={allocating} onClick={() => void confirm()}>
              Allocate {confirming.points} points
            </button>
            <button type="button" className="button button--secondary" onClick={() => setConfirming(null)}>
              Cancel
            </button>
          </div>
        </Dialog>
      )}
    </div>
  );
}
