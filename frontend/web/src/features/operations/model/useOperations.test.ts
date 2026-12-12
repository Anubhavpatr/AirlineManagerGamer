import { afterEach, describe, expect, it, vi } from "vitest";
import { act, waitFor } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as api from "../api/operationsApi";
import { market, marketDetail } from "../testing/fixtures";
import { operationsKeys } from "./queryKeys";
import { useGameClock, useRouteMarkets, useSetFares } from "./useOperations";

afterEach(() => vi.restoreAllMocks());

describe("useSetFares", () => {
  it("writes the server's answer into the list and marks every route key stale without re-reading", async () => {
    const saved = market({ fares: { economy: 600, business: 1404, first: 2430 }, faresChangeableAt: "2066-09-13T00:00:00Z" });
    vi.spyOn(api, "setFares").mockResolvedValue(saved);
    const list = vi.spyOn(api, "listRouteMarkets");
    const { result, client } = renderHookWithClient(() => useSetFares());
    client.setQueryData(operationsKeys.routes.list(), [market(), market({ routeId: "r-2" })]);
    client.setQueryData(operationsKeys.routes.detail("r-1"), marketDetail());

    let error: ApiError | null = new ApiError(0, "x", "x");
    await act(async () => {
      error = await result.current.save("r-1", saved.fares);
    });
    expect(error).toBeNull();
    expect(api.setFares).toHaveBeenCalledWith("r-1", saved.fares);
    expect(client.getQueryData<api.RouteMarket[]>(operationsKeys.routes.list())?.[0]).toEqual(saved);
    expect(client.getQueryState(operationsKeys.routes.list())?.isInvalidated).toBe(true);
    expect(client.getQueryState(operationsKeys.routes.detail("r-1"))?.isInvalidated).toBe(true);
    expect(list).not.toHaveBeenCalled();
  });

  it("resolves to the rejection, and shows the route as saving while in flight", async () => {
    let reject: (e: unknown) => void = () => {};
    vi.spyOn(api, "setFares").mockImplementation(() => new Promise((_ok, no) => (reject = no)));
    const { result } = renderHookWithClient(() => useSetFares());
    let pending: Promise<ApiError | null> = Promise.resolve(null);
    act(() => {
      pending = result.current.save("r-1", market().fares);
    });
    await waitFor(() => expect(result.current.saving.has("r-1")).toBe(true));
    await act(async () => reject(new ApiError(409, "operations.fare_change_cooldown", "wait")));
    expect(await pending).toMatchObject({ code: "operations.fare_change_cooldown" });
    expect(result.current.saving.size).toBe(0);
  });
});

describe("read hooks", () => {
  it("loads the markets, then reports an error with a reload", async () => {
    vi.spyOn(api, "listRouteMarkets").mockRejectedValue(new ApiError(503, "http.503", "down"));
    const { result } = renderHookWithClient(() => useRouteMarkets());
    expect(result.current.status).toBe("loading");
    await waitFor(() => expect(result.current.status).toBe("error"));
  });

  it("reads Home's game clock through Home's key", async () => {
    const { result, client } = renderHookWithClient(() => useGameClock());
    act(() => {
      client.setQueryData(homeKeys.dashboard(), { gameTime: { now: "2066-09-12T10:00:00Z", speed: 60 } });
    });
    await waitFor(() => expect(result.current).toMatchObject({ now: "2066-09-12T10:00:00Z", speed: 60 }));
  });
});
