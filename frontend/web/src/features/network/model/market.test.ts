import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { INV, LGW, LHR, MAN, routeQuote } from "../testing/fixtures";
import { acceptedCategoriesText, AvailabilityContext, QuoteState, sortAirports, unavailableReason } from "./market";

const ready = (to: string, distanceKm: number): QuoteState => ({ status: "ready", value: { kind: "route", quote: routeQuote(to, { distanceKm }) } });
const route = (quotes: Record<string, QuoteState> = {}, served: string[] = []): AvailabilityContext => ({
  mode: "route",
  originIata: "LHR",
  ownedHubIatas: new Set(),
  servedIatas: new Set(served),
  quotes
});

describe("acceptedCategoriesText", () => {
  it("names the range 1..runwayCategory", () => {
    expect(acceptedCategoriesText(1)).toBe("Category 1");
    expect(acceptedCategoriesText(8)).toBe("Categories 1–8");
  });
});

describe("unavailableReason", () => {
  it("disables the hub itself in route mode", () => {
    expect(unavailableReason(LHR, route())).toBe("This is your hub");
  });

  it("disables an airport under 100 km by the quote's distance, and by network.too_close", () => {
    expect(unavailableReason(LGW, route({ LGW: ready("LGW", 99) }))).toBe("Closer than 100 km to LHR");
    expect(unavailableReason(LGW, route({ LGW: ready("LGW", 100) }))).toBeNull();
    const tooClose: QuoteState = { status: "error", error: new ApiError(400, "network.too_close", "too close") };
    expect(unavailableReason(LGW, route({ LGW: tooClose }))).toBe("Closer than 100 km to LHR");
  });

  it("keeps a row enabled while its quote loads or after another error (the server stays the backstop)", () => {
    expect(unavailableReason(MAN, route({ MAN: { status: "loading" } }))).toBeNull();
    expect(unavailableReason(MAN, route({ MAN: { status: "error", error: new ApiError(500, "http.500", "boom") } }))).toBeNull();
  });

  it("disables a destination already flown from the hub", () => {
    expect(unavailableReason(MAN, route({}, ["MAN"]))).toBe("You already fly LHR – MAN");
  });

  it("disables only the player's own hubs in hub mode", () => {
    const hub: AvailabilityContext = { ...route(), mode: "hub", originIata: null, ownedHubIatas: new Set(["LHR"]) };
    expect(unavailableReason(LHR, hub)).toBe("Already one of your hubs");
    expect(unavailableReason(MAN, hub)).toBeNull();
  });
});

describe("sortAirports", () => {
  const airports = [MAN, INV, LHR, LGW];

  it("sorts busiest first", () => {
    expect(sortAirports(airports, "passengers", {}).map((a) => a.iata)).toEqual(["LHR", "LGW", "MAN", "INV"]);
  });

  it("sorts nearest first by quoted distance, unquoted airports last (busiest first)", () => {
    const quotes = { MAN: ready("MAN", 260), INV: ready("INV", 720), LGW: { status: "loading" } as QuoteState };
    expect(sortAirports(airports, "distance", quotes).map((a) => a.iata)).toEqual(["MAN", "INV", "LHR", "LGW"]);
  });
});
