import { formatAmount } from "../../../shared/lib/format";
import { AircraftOrder, AircraftOrderStatus } from "../api/fleetApi";

/** Plain rules of multiple-aircraft orders (round 11, brief F-a to F-c). The server stays the authority. */

/** `1 <= n <= 10` per order (brief F-a). */
export const QUANTITY_MIN = 1;
export const QUANTITY_MAX = 10;

/** Null when `text` is an allowed quantity, else why not. */
export function quantityError(text: string): string | null {
  const trimmed = text.trim();
  if (trimmed === "") return "Enter how many aircraft.";
  const value = Number(trimmed);
  if (!Number.isInteger(value)) return "Enter a whole number.";
  if (value < QUANTITY_MIN || value > QUANTITY_MAX) return `Between ${QUANTITY_MIN} and ${QUANTITY_MAX}.`;
  return null;
}

/** The quantity typed, or null when it is not allowed. */
export function quantityOf(text: string): number | null {
  return quantityError(text) === null ? Number(text.trim()) : null;
}

/** Quantity 1 keeps the single-aircraft endpoint (no discount); more goes through an order. */
export function usesOrder(quantity: number): boolean {
  return quantity > 1;
}

/** Basis points as a percentage with one decimal: 450 → "4.5 %", 0 → "0.0 %". */
export function discountPercentText(bp: number): string {
  return `${(bp / 100).toFixed(1)} %`;
}

/** COMPLETED, REJECTED and TIMED_OUT end the poll; PAYMENT_PENDING and PAID keep it going. */
export function isOrderSettled(status: AircraftOrderStatus): boolean {
  return status === "COMPLETED" || status === "REJECTED" || status === "TIMED_OUT";
}

export type OrderTone = "busy" | "good" | "bad";

export function orderTone(status: AircraftOrderStatus): OrderTone {
  if (status === "COMPLETED") return "good";
  if (status === "REJECTED" || status === "TIMED_OUT") return "bad";
  return "busy";
}

/** "1 of 3 aircraft created". */
export function orderProgressText(order: Pick<AircraftOrder, "created" | "quantity">): string {
  return `${order.created} of ${order.quantity} aircraft created`;
}

/** The order's state in words, for the status line on the Fleet page. */
export function orderStatusText(order: AircraftOrder, modelName: string): string {
  const what = `Order of ${order.quantity} ${modelName} for ${formatAmount(order.total)} cash`;
  switch (order.status) {
    case "PAYMENT_PENDING":
      return `${what}: waiting for the payment.`;
    case "PAID":
      return `${what}: paid, ${orderProgressText(order)}.`;
    case "COMPLETED":
      return `${what}: complete, ${orderProgressText(order)}. They are on their way to your hub.`;
    case "REJECTED":
      return `${what}: rejected, not enough cash. Nothing was charged.`;
    case "TIMED_OUT":
      return `${what}: the payment was not confirmed in time. Any amount taken is refunded.`;
  }
}
