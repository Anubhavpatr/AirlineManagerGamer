import { useCallback, useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { AircraftOrder, getOrder, placeOrder, PlaceOrderRequest } from "../api/fleetApi";
import { isOrderSettled } from "./orders";
import { fleetKeys, fleetMutations, orderKeys } from "./queryKeys";

export type PlaceOrderResult = { ok: true; order: AircraftOrder } | { ok: false; error: ApiError };

/** The order the page follows: the 202 answer and the model's name for the status line. */
export interface PlacedOrder {
  accepted: AircraftOrder;
  modelName: string;
}

export interface UsePlaceOrder {
  /** The last order placed on this page, until dismissed. */
  placed: PlacedOrder | null;
  place: (request: PlaceOrderRequest, modelName: string) => Promise<PlaceOrderResult>;
  /** Hides a settled order's status line. */
  dismiss: () => void;
}

/**
 * Multiple-aircraft orders (round 11, brief Part 3): `POST /fleet/orders` answers 202
 * PAYMENT_PENDING; the page then mounts the order's status line, which follows it with
 * `useFollowOrder`. Home is invalidated at once (the wallet is debited soon).
 */
export function usePlaceOrder(): UsePlaceOrder {
  const queryClient = useQueryClient();
  const [placed, setPlaced] = useState<PlacedOrder | null>(null);
  const { mutateAsync } = useMutation({
    mutationKey: fleetMutations.placeOrder,
    mutationFn: ({ request }: { request: PlaceOrderRequest; modelName: string }) => placeOrder(request),
    onSuccess: (accepted, { modelName }) => {
      setPlaced({ accepted, modelName });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    }
  });

  const place = useCallback(
    async (request: PlaceOrderRequest, modelName: string): Promise<PlaceOrderResult> => {
      try {
        return { ok: true, order: await mutateAsync({ request, modelName }) };
      } catch (e) {
        return { ok: false, error: toApiError(e, "Could not place the order.") };
      }
    },
    [mutateAsync]
  );
  const dismiss = useCallback(() => setPlaced(null), []);
  return { placed, place, dismiss };
}

export interface FollowedOrder {
  /** The latest read, or the 202 answer before the first read. */
  order: AircraftOrder;
  /** The poll gave up before the order settled ("still processing"). */
  slow: boolean;
  /** Polls a "still processing" order again. */
  recheck: () => void;
}

/**
 * Follows one order with `usePollUntilSettled` on `GET /fleet/orders/{id}` until COMPLETED,
 * REJECTED or TIMED_OUT (PAYMENT_PENDING and PAID keep polling). Each read that created aircraft,
 * and the settled one, invalidates the fleet list and Home. Called by the order's status line, which
 * the page mounts only while an order is followed, so an idle Fleet page runs no extra poll.
 */
export function useFollowOrder(accepted: AircraftOrder, poll: PollTuning = DEFAULT_POLL): FollowedOrder {
  const queryClient = useQueryClient();
  const lastCreated = useRef(new Map<string, number>([[accepted.orderId, accepted.created]]));
  const polling = usePollUntilSettled<AircraftOrder>({
    ids: [accepted.orderId],
    queryKey: orderKeys.poll,
    read: getOrder,
    isSettled: (o) => isOrderSettled(o.status),
    seed: (id) => (id === accepted.orderId ? accepted : null),
    onRead: (order) => {
      const before = lastCreated.current.get(order.orderId) ?? 0;
      lastCreated.current.set(order.orderId, order.created);
      if (order.created !== before || isOrderSettled(order.status)) {
        void queryClient.invalidateQueries({ queryKey: fleetKeys.aircraft.list() });
        void queryClient.invalidateQueries({ queryKey: homeKeys.all });
      }
    },
    poll
  });
  const order = polling.values.get(accepted.orderId) ?? accepted;
  const { recheck: recheckId } = polling;
  const recheck = useCallback(() => recheckId(accepted.orderId), [recheckId, accepted.orderId]);
  return { order, slow: polling.slow.has(accepted.orderId) && !isOrderSettled(order.status), recheck };
}
