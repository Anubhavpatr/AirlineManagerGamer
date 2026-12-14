import { formatAmount } from "../../../shared/lib/format";
import { CharacteristicPoints, PointCharacteristic } from "../api/progressionApi";

/**
 * Client copy of the allocation rules (brief section A): points move from the pool to one
 * characteristic in steps of `step` (10), at most `capPerCharacteristic` (300) allocated to each,
 * final. The server stays the authority.
 */

/** The most that can go to `characteristic` now, a multiple of the step (0 when nothing can). */
export function maxAllocatable(state: CharacteristicPoints, characteristic: PointCharacteristic): number {
  const room = Math.max(0, state.capPerCharacteristic - state.allocated[characteristic]);
  const most = Math.min(room, state.unallocated);
  return Math.floor(most / state.step) * state.step;
}

/** Null when `text` points may go to `characteristic`, else why not. */
export function allocationError(text: string, state: CharacteristicPoints, characteristic: PointCharacteristic): string | null {
  const trimmed = text.trim();
  if (trimmed === "") return "Enter a number of points.";
  const value = Number(trimmed);
  if (!Number.isInteger(value) || value <= 0) return "Enter a whole number of points above 0.";
  if (value % state.step !== 0) return `Points go in steps of ${state.step}.`;
  if (value > state.unallocated) return `You have ${formatAmount(state.unallocated)} unallocated points.`;
  if (state.allocated[characteristic] + value > state.capPerCharacteristic) {
    const room = Math.max(0, state.capPerCharacteristic - state.allocated[characteristic]);
    return room === 0 ? `This characteristic already has the maximum of ${state.capPerCharacteristic} points.` : `At most ${room} more points fit (cap ${state.capPerCharacteristic}).`;
  }
  return null;
}

/** Share of the cap reached, 0..1, for the meter. */
export function capShare(allocated: number, cap: number): number {
  if (cap <= 0) return 0;
  return Math.min(1, Math.max(0, allocated / cap));
}
