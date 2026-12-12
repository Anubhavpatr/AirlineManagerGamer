import { afterEach, describe, expect, it, vi } from "vitest";
import { act, waitFor } from "@testing-library/react";
import * as networkApi from "../api/networkApi";
import { hubQuote, INV, LGW, LHR, MAN, marketAirport, routeQuote } from "../testing/fixtures";
import { QUOTE_CONCURRENCY, useQuotes } from "./useQuotes";
import { renderHookWithClient } from "../../../shared/testing/render";

afterEach(() => vi.restoreAllMocks());

describe("useQuotes", () => {
  it("quotes each route row from the origin, skipping the given airports", async () => {
    const quote = vi.spyOn(networkApi, "quoteRoute").mockImplementation(async (_from, to) => routeQuote(to));
    const airports = [LHR, LGW, MAN];
    const { result } = renderHookWithClient(() => useQuotes("route", "LHR", airports, new Set(["LHR"])));

    await waitFor(() => expect(result.current.quotes.MAN?.status).toBe("ready"));
    expect(result.current.quotes.LHR).toBeUndefined();
    expect(quote.mock.calls.map((c) => c.join("-")).sort()).toEqual(["LHR-LGW", "LHR-MAN"]);
  });

  it("quotes hub prices in hub mode", async () => {
    vi.spyOn(networkApi, "quoteHub").mockImplementation(async (iata) => hubQuote(iata, 500_000));
    const airports = [MAN];
    const { result } = renderHookWithClient(() => useQuotes("hub", null, airports, new Set()));
    await waitFor(() => expect(result.current.quotes.MAN).toEqual({ status: "ready", value: { kind: "hub", quote: hubQuote("MAN", 500_000) } }));
  });

  it(`keeps at most ${QUOTE_CONCURRENCY} requests in flight`, async () => {
    let inFlight = 0;
    let peak = 0;
    const resolvers: Array<() => void> = [];
    vi.spyOn(networkApi, "quoteHub").mockImplementation(
      (iata) =>
        new Promise((resolve) => {
          inFlight++;
          peak = Math.max(peak, inFlight);
          resolvers.push(() => {
            inFlight--;
            resolve(hubQuote(iata, 1));
          });
        })
    );
    const airports = Array.from({ length: 9 }, (_, i) => marketAirport({ iata: `A${i}X` }));
    const { result } = renderHookWithClient(() => useQuotes("hub", null, airports, new Set()));

    while (Object.values(result.current.quotes).some((q) => q.status === "loading")) {
      await act(async () => {
        resolvers.splice(0).forEach((r) => r());
      });
    }
    expect(peak).toBe(QUOTE_CONCURRENCY);
    expect(Object.keys(result.current.quotes)).toHaveLength(9);
  });

  it("asks again after invalidate", async () => {
    const quote = vi.spyOn(networkApi, "quoteHub").mockResolvedValue(hubQuote("INV", 1));
    const airports = [INV];
    const { result } = renderHookWithClient(() => useQuotes("hub", null, airports, new Set()));
    await waitFor(() => expect(result.current.quotes.INV?.status).toBe("ready"));
    act(() => result.current.invalidate());
    await waitFor(() => expect(quote).toHaveBeenCalledTimes(2));
  });
});
