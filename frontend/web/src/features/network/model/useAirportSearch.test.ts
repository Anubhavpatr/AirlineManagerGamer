import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import * as worldApi from "../api/worldApi";
import { Airport } from "../api/worldApi";
import { cancelReasonText, errorMessage } from "./messages";
import { ApiError } from "../../../shared/api/ApiError";
import { useAirportSearch } from "./useAirportSearch";
import { renderHookWithClient } from "../../../shared/testing/render";

const dxb: Airport = { iata: "DXB", name: "Dubai International", city: "Dubai", countryCode: "AE", latitude: 25.25, longitude: 55.36, runwayMeters: 4447 };

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("useAirportSearch", () => {
  it("waits for a pause in typing, then searches once with the trimmed query", async () => {
    const search = vi.spyOn(worldApi, "searchAirports").mockResolvedValue([dxb]);
    const { result } = renderHookWithClient(() => useAirportSearch(250));

    act(() => result.current.setQuery("D"));
    expect(result.current.status).toBe("idle");
    act(() => result.current.setQuery("Du"));
    act(() => result.current.setQuery("Dub "));
    expect(result.current.status).toBe("loading");
    await act(() => vi.advanceTimersByTimeAsync(250));

    expect(search).toHaveBeenCalledOnce();
    expect(search).toHaveBeenCalledWith("Dub");
    expect(result.current).toMatchObject({ status: "ready", airports: [dxb] });
  });

  it("ignores an answer to a query that has changed since", async () => {
    let answerFirst: (a: Airport[]) => void = () => {};
    vi.spyOn(worldApi, "searchAirports")
      .mockImplementationOnce(() => new Promise((resolve) => (answerFirst = resolve)))
      .mockResolvedValue([]);
    const { result } = renderHookWithClient(() => useAirportSearch(250));

    act(() => result.current.setQuery("Dub"));
    await act(() => vi.advanceTimersByTimeAsync(250));
    act(() => result.current.setQuery("Zzz"));
    await act(async () => answerFirst([dxb]));
    expect(result.current.airports).toEqual([]);
    await act(() => vi.advanceTimersByTimeAsync(250));
    expect(result.current).toMatchObject({ status: "ready", airports: [] });
  });

  it("reports a failed search", async () => {
    vi.spyOn(worldApi, "searchAirports").mockRejectedValue(new ApiError(400, "world.invalid_airport_search", "Too long"));
    const { result } = renderHookWithClient(() => useAirportSearch(0));
    act(() => result.current.setQuery("Dub"));
    await act(() => vi.advanceTimersByTimeAsync(0));
    expect(result.current).toMatchObject({ status: "error", message: "Too long", airports: [] });
  });
});

describe("messages", () => {
  it("maps known codes to plain words and falls back to the server's detail", () => {
    expect(errorMessage(new ApiError(409, "network.route_exists", "x"))).toMatch(/already/);
    expect(errorMessage(new ApiError(500, "http.500", "Server exploded"))).toBe("Server exploded");
  });

  it("explains cancel reasons", () => {
    expect(cancelReasonText("wallet.insufficient_funds")).toBe("Not enough cash to pay the opening cost.");
    expect(cancelReasonText("network.payment_timeout")).toBe("The payment was not confirmed in time.");
    expect(cancelReasonText(null)).toBe("The request was cancelled.");
    expect(cancelReasonText("something.new")).toBe("The request was cancelled.");
  });
});
