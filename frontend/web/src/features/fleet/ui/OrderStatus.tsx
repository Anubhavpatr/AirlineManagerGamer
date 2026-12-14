import { PollTuning } from "../../../shared/query/usePollUntilSettled";
import { AircraftOrder } from "../api/fleetApi";
import { orderStatusText, orderTone } from "../model/orders";
import { useFollowOrder } from "../model/useAircraftOrder";

interface Props {
  accepted: AircraftOrder;
  modelName: string;
  poll?: PollTuning;
  onDismiss: () => void;
}

/**
 * The status line of a multiple-aircraft order (round 11): follows it until it settles, shows the
 * progress ("paid, 2 of 3 aircraft created"), the end state in words, or "Still processing" with
 * Check again. Mounted by the Fleet page only while an order is followed.
 */
export function OrderStatus({ accepted, modelName, poll, onDismiss }: Props) {
  const { order, slow, recheck } = useFollowOrder(accepted, poll);
  const tone = orderTone(order.status);
  return (
    <div className="fleet-order" data-testid="order-status">
      {slow ? (
        <div className="route-card__note">
          <p>
            Still processing. The order of {order.quantity} {modelName} is taking longer than usual.
          </p>
          <button type="button" className="button button--secondary button--small" onClick={recheck}>
            Check again
          </button>
        </div>
      ) : (
        <p className={`route-card__note${tone === "bad" ? " route-card__note--bad" : ""}`} role={tone === "bad" ? "alert" : "status"} data-status={order.status}>
          {tone === "busy" && <span className="spinner" aria-hidden="true" />}
          {orderStatusText(order, modelName)}
          {tone !== "busy" && (
            <button type="button" className="button button--secondary button--small" onClick={onDismiss}>
              Dismiss
            </button>
          )}
        </p>
      )}
    </div>
  );
}
