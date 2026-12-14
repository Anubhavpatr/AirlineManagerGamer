import { useCallback, useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { AircraftOrder, getOrder, placeOrder, PlaceOrderRequest } from "../api/fleetApi";
import { isOrderSettled } from "./orders";
import { fleetKeys, fleetMutations, orderKeys } from "./queryKeys";

export type PlaceOrderResult = { ok: true; order: AircraftOrder } | { ok: false; error: ApiError };

/** The followed order: the 202, then each read. */
export interface FollowedOrder {
  order: AircraftOrder;
  /** The model's name, for the status line. */
  modelName: string;
  /** The poll gave up before the order settled ("still processing"). */
  slow: boolean;
}

export interface UseAircraftOrder {
  followed: FollowedOrder | null;
  place: (request: PlaceOrderRequest, modelName: string) => Promise<PlaceOrderResult>;
  /** Polls a "still processing" order again. */
  recheck: () => void;
  /** Hides a settled order's status line. */
  dismiss: () => void;
}

/**
 * Multiple-aircraft orders (round 11, brief Part 3): `POST /fleet/orders` answers 202
 * PAYMENT_PENDING; the order is then polled with `usePollUntilSettled` on `GET /fleet/orders/{id}`
 * until COMPLETED, REJECTED or TIMED_OUT (PAID keeps polling while the aircraft are created). Each
 * read that created aircraft, and the settled one, invalidates the fleet list and Home.
 */
export function useAircraftOrder(poll: PollTuning = DEFAULT_POLL): UseAircraftOrder {
  const queryClient = useQueryClient();
  const [followedId, setFollowedId] = useState<string | null>(null);
  const seeds = useRef(new Map<string, { order: AircraftOrder; modelName: string }>());
  const lastCreated = useRef(new Map<string, number>());

  const refreshFleet = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: fleetKeys.aircraft.list() });
    void queryClient.invalidateQueries({ queryKey: homeKeys.all });
  }, [queryClient]);

  const polling = usePollUntilSettled<AircraftOrder>({
    ids: followedId ? [followedId] : [],
    queryKey: orderKeys.poll,
    read: getOrder,
    isSettled: (o) => isOrderSettled(o.status),
    seed: (id) => seeds.current.get(id)?.order ?? null,
    onRead: (order) => {
      const before = lastCreated.current.get(order.orderId) ?? 0;
      lastCreated.current.set(order.orderId, order.created);
      if (order.created !== before || isOrderSettled(order.status)) refreshFleet();
    },
    poll
  });

  const { mutateAsync } = useMutation({
    mutationKey: fleetMutations.placeOrder,
    mutationFn: ({ request }: { request: PlaceOrderRequest; modelName: string }) => placeOrder(request),
    onSuccess: (order, { modelName }) => {
      seeds.current.set(order.orderId, { order, modelName });
      lastCreated.current.set(order.orderId, order.created);
      setFollowedId(order.orderId);
      // The wallet is debited soon: Home's cash and fleet counts follow.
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

  const { recheck: recheckId } = polling;
  const recheck = useCallback(() => {
    if (followedId) recheckId(followedId);
  }, [followedId, recheckId]);
  const dismiss = useCallback(() => setFollowedId(null), []);

  let followed: FollowedOrder | null = null;
  if (followedId) {
    const seed = seeds.current.get(followedId);
    const order = polling.values.get(followedId) ?? seed?.order ?? null;
    if (order) followed = { order, modelName: seed?.modelName ?? order.modelId, slow: polling.slow.has(followedId) && !isOrderSettled(order.status) };
  }

  return { followed, place, recheck, dismiss };
}
