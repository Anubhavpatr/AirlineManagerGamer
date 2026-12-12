import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, within } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import * as worldApi from "../api/worldApi";
import { MarketAirport } from "../api/worldApi";
import { BrowserMode, QuoteState } from "../model/market";
import { useAirportBrowser } from "../model/useAirportBrowser";
import { CONTINENTS, EU_COUNTRIES, hubQuote, INV, LGW, LHR, MAN, routeQuote } from "../testing/fixtures";
import { AirportBrowser } from "./AirportBrowser";
import { renderWithClient } from "../../../shared/testing/render";

interface HarnessProps {
  mode: BrowserMode;
  quotes?: Record<string, QuoteState>;
  originIata?: string | null;
  owned?: string[];
  served?: string[];
  onChoose?: (a: MarketAirport) => void;
}

function Harness({ mode, quotes = {}, originIata = null, owned = [], served = [], onChoose = () => {} }: HarnessProps) {
  const model = useAirportBrowser();
  return (
    <AirportBrowser
      mode={mode}
      model={model}
      quotes={quotes}
      originIata={originIata}
      ownedHubIatas={new Set(owned)}
      servedIatas={new Set(served)}
      selectedIata={null}
      onChoose={onChoose}
    />
  );
}

const routeReady = (to: string, distanceKm: number, extra = {}): QuoteState => ({
  status: "ready",
  value: { kind: "route", quote: routeQuote(to, { from: "LHR", distanceKm, ...extra }) }
});

async function browseToUk() {
  fireEvent.click(await screen.findByRole("button", { name: /^Europe/ }));
  fireEvent.click(await screen.findByRole("button", { name: /^United Kingdom/ }));
  await screen.findByRole("table");
}

const rowIatas = () => screen.getAllByRole("row").slice(1).map((r) => r.getAttribute("data-testid")!.replace("airport-", ""));

beforeEach(() => {
  vi.spyOn(worldApi, "listContinents").mockResolvedValue(CONTINENTS);
  vi.spyOn(worldApi, "listCountries").mockResolvedValue(EU_COUNTRIES);
  vi.spyOn(worldApi, "listCountryAirports").mockResolvedValue([LHR, LGW, MAN, INV]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("AirportBrowser: three levels", () => {
  it("goes continents → countries → airports with counts, and breadcrumbs go back a level", async () => {
    renderWithClient(<Harness mode="hub" />);

    const continents = await screen.findByRole("list", { name: "Continents" });
    expect(within(continents).getAllByRole("button").map((b) => b.textContent)).toEqual([
      "Asia14 countries · 61 airports",
      "Europe22 countries · 70 airports"
    ]);
    fireEvent.click(screen.getByRole("button", { name: /^Europe/ }));

    const heading = await screen.findByRole("heading", { name: "Countries in Europe" });
    expect(document.activeElement).toBe(heading); // focus follows the step
    expect(worldApi.listCountries).toHaveBeenCalledWith("EU");
    expect(await screen.findByRole("button", { name: /^France/ })).toHaveProperty("textContent", "France6 airports");
    fireEvent.click(screen.getByRole("button", { name: /^United Kingdom/ }));

    expect(await screen.findByRole("heading", { name: "Airports in United Kingdom" })).toBeTruthy();
    expect(worldApi.listCountryAirports).toHaveBeenCalledWith("GB");
    const crumbs = screen.getByRole("navigation", { name: "Where you are in the world" });
    expect(within(crumbs).getByText("United Kingdom").getAttribute("aria-current")).toBe("location");

    fireEvent.click(within(crumbs).getByRole("button", { name: "Europe" }));
    expect(await screen.findByRole("heading", { name: "Countries in Europe" })).toBeTruthy();
    fireEvent.click(within(screen.getByRole("navigation", { name: "Where you are in the world" })).getByRole("button", { name: "World" }));
    expect(await screen.findByRole("heading", { name: "Choose a continent" })).toBeTruthy();
    expect(worldApi.listCountries).toHaveBeenCalledTimes(1); // cached
  });

  it("shows the airport facts: name and IATA, city, passengers with stars, runway, tax", async () => {
    renderWithClient(<Harness mode="hub" />);
    await browseToUk();

    const row = screen.getByTestId("airport-LHR");
    expect(within(row).getByRole("rowheader").textContent).toBe("Heathrow LHR");
    expect(row.textContent).toContain("London");
    expect(row.textContent).toContain("79M");
    expect(within(row).getByRole("img", { name: "Traffic 5 of 5 stars" }).textContent).toBe("★★★★★");
    expect(within(screen.getByTestId("airport-INV")).getByRole("img", { name: "Traffic 1 of 5 stars" })).toBeTruthy();
    expect(row.textContent).toContain("Cat. 8");
    expect(row.textContent).toContain("4,450");
  });

  it("offers Try again when a level cannot load", async () => {
    vi.mocked(worldApi.listCountries).mockRejectedValueOnce(new ApiError(404, "world.continent_not_found", "raw"));
    renderWithClient(<Harness mode="hub" />);
    fireEvent.click(await screen.findByRole("button", { name: /^Europe/ }));

    expect((await screen.findByRole("alert")).textContent).toBe("This continent is not part of the game world.");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByRole("button", { name: /^France/ })).toBeTruthy();
  });
});

describe("AirportBrowser: hub mode", () => {
  it("shows the hub price from the quote (Free for the first hub) and disables the player's own hubs", async () => {
    const onChoose = vi.fn();
    const quotes: Record<string, QuoteState> = {
      LGW: { status: "ready", value: { kind: "hub", quote: hubQuote("LGW", 510_000) } },
      MAN: { status: "ready", value: { kind: "hub", quote: hubQuote("MAN", 0, true) } },
      INV: { status: "loading" }
    };
    renderWithClient(<Harness mode="hub" quotes={quotes} owned={["LHR"]} onChoose={onChoose} />);
    await browseToUk();

    expect(screen.getByRole("columnheader", { name: "Hub price" })).toBeTruthy();
    expect(screen.queryByRole("columnheader", { name: "Distance" })).toBeNull();
    expect(screen.queryByLabelText("Sort airports by")).toBeNull();
    expect(screen.getByTestId("airport-LGW").textContent).toContain("510,000");
    expect(screen.getByTestId("airport-MAN").textContent).toContain("Free");
    expect(within(screen.getByTestId("airport-INV")).getByLabelText("Getting the price")).toBeTruthy();

    const own = screen.getByRole("button", { name: "Choose Heathrow (LHR)" }) as HTMLButtonElement;
    expect(own.disabled).toBe(true);
    expect(document.getElementById(own.getAttribute("aria-describedby")!)!.textContent).toBe("Already one of your hubs");

    fireEvent.click(screen.getByRole("button", { name: "Choose Gatwick (LGW)" }));
    expect(onChoose).toHaveBeenCalledWith(LGW);
  });
});

describe("AirportBrowser: route mode", () => {
  const quotes: Record<string, QuoteState> = {
    LGW: { status: "error", error: new ApiError(400, "network.too_close", "too close") },
    MAN: routeReady("MAN", 262, { price: 76_200, grossPrice: 76_200, discountPercent: 0 }),
    INV: routeReady("INV", 715, { price: 36_450, grossPrice: 121_500, discountPercent: 70 })
  };

  it("shows distance and the net price with its discount badge; disables the hub and airports under 100 km with the reason", async () => {
    renderWithClient(<Harness mode="route" originIata="LHR" quotes={quotes} />);
    await browseToUk();

    expect(screen.getByRole("columnheader", { name: "Route price" })).toBeTruthy();
    const inv = screen.getByTestId("airport-INV");
    expect(inv.textContent).toContain("715 km");
    expect(inv.textContent).toContain("36,450");
    expect(within(inv).getByLabelText("70 percent off 121,500").textContent).toBe("−70 %");
    expect(screen.getByTestId("airport-MAN").textContent).not.toContain("%");

    const hub = screen.getByRole("button", { name: "Choose Heathrow (LHR)" }) as HTMLButtonElement;
    expect(hub.disabled).toBe(true);
    expect(within(screen.getByTestId("airport-LHR")).getByText("This is your hub")).toBeTruthy();
    const near = screen.getByRole("button", { name: "Choose Gatwick (LGW)" }) as HTMLButtonElement;
    expect(near.disabled).toBe(true);
    expect(document.getElementById(near.getAttribute("aria-describedby")!)!.textContent).toBe("Closer than 100 km to LHR");
    expect((screen.getByRole("button", { name: "Choose Manchester (MAN)" }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("sorts by passengers (default) or by distance, with aria-sort on the column", async () => {
    renderWithClient(<Harness mode="route" originIata="LHR" quotes={quotes} />);
    await browseToUk();

    expect(rowIatas()).toEqual(["LHR", "LGW", "MAN", "INV"]);
    expect(screen.getByRole("columnheader", { name: "Passengers / year" }).getAttribute("aria-sort")).toBe("descending");

    fireEvent.change(screen.getByLabelText("Sort airports by"), { target: { value: "distance" } });
    expect(rowIatas()).toEqual(["MAN", "INV", "LHR", "LGW"]);
    expect(screen.getByRole("columnheader", { name: "Distance" }).getAttribute("aria-sort")).toBe("ascending");
    expect(screen.getByRole("columnheader", { name: "Passengers / year" }).getAttribute("aria-sort")).toBe("none");
  });

  it("disables destinations already flown from the hub", async () => {
    renderWithClient(<Harness mode="route" originIata="LHR" quotes={quotes} served={["MAN"]} />);
    await browseToUk();
    expect((screen.getByRole("button", { name: "Choose Manchester (MAN)" }) as HTMLButtonElement).disabled).toBe(true);
    expect(within(screen.getByTestId("airport-MAN")).getByText("You already fly LHR – MAN")).toBeTruthy();
  });

  it("is operable with the keyboard: every step is a real button, reachable by Tab", async () => {
    renderWithClient(<Harness mode="route" originIata="LHR" quotes={quotes} />);
    const europe = await screen.findByRole("button", { name: /^Europe/ });
    expect(europe.tagName).toBe("BUTTON");
    europe.focus();
    expect(document.activeElement).toBe(europe);
    fireEvent.click(europe); // Enter/Space on a native button fire click
    const uk = await screen.findByRole("button", { name: /^United Kingdom/ });
    expect(uk.tagName).toBe("BUTTON");
  });
});
