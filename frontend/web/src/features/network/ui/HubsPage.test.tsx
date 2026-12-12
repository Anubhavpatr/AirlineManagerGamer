import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../api/networkApi";
import * as worldApi from "../api/worldApi";
import { CONTINENTS, EU_COUNTRIES, hub, hubQuote, LGW, LHR, MAN } from "../testing/fixtures";
import { HubsPage } from "./HubsPage";
import { renderWithClient } from "../../../shared/testing/render";

function renderPage() {
  renderWithClient(
    <MemoryRouter>
      <HubsPage />
    </MemoryRouter>
  );
}

async function browseToUk() {
  fireEvent.click(await screen.findByRole("button", { name: /^Europe/ }));
  fireEvent.click(await screen.findByRole("button", { name: /^United Kingdom/ }));
  await screen.findByRole("table");
}

const tick = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  vi.spyOn(worldApi, "listContinents").mockResolvedValue(CONTINENTS);
  vi.spyOn(worldApi, "listCountries").mockResolvedValue(EU_COUNTRIES);
  vi.spyOn(worldApi, "listCountryAirports").mockResolvedValue([LHR, LGW, MAN]);
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("HubsPage: first hub", () => {
  it("opens the browser at once and makes the chosen airport the free first hub", async () => {
    const list = vi.spyOn(networkApi, "listHubs").mockResolvedValueOnce([]).mockResolvedValue([hub({ iata: "LHR", name: "Heathrow", city: "London", countryCode: "GB" })]);
    vi.spyOn(networkApi, "quoteHub").mockImplementation(async (iata) => hubQuote(iata, 0, true));
    const buy = vi.spyOn(networkApi, "buyHub").mockResolvedValue({ hubId: "h-1", status: "ACTIVE", price: 0 });
    renderPage();

    expect(await screen.findByRole("heading", { name: "Choose your first hub (free)" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Buy another hub" })).toBeNull();
    await browseToUk();
    await waitFor(() => expect(screen.getByTestId("airport-LHR").textContent).toContain("Free"));
    fireEvent.click(screen.getByRole("button", { name: "Choose Heathrow (LHR)" }));

    const confirm = await screen.findByRole("group", { name: "Confirm the hub" });
    expect(confirm.textContent).toContain("Make LHR your first hub? It is free.");
    expect(buy).not.toHaveBeenCalled();
    fireEvent.click(within(confirm).getByRole("button", { name: "Choose this hub" }));

    await waitFor(() => expect(buy).toHaveBeenCalledWith("LHR"));
    expect((await screen.findByText("LHR is now your hub.")).closest("[role=status]")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Open your first route" }).getAttribute("href")).toBe("/network/new");
    const card = await screen.findByTestId("hub-h-1");
    expect(within(card).getByText("Active")).toBeTruthy();
    expect(screen.queryByRole("heading", { name: "Choose your first hub (free)" })).toBeNull();
    await waitFor(() => expect(list).toHaveBeenCalledTimes(2)); // the server's copy replaces the guess
  });
});

describe("HubsPage: list", () => {
  it("lists each hub with passengers, accepted categories, tax, routes, total km, price and status", async () => {
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([
      hub({ routeCount: 3, totalRouteKm: 12_840 }),
      hub({ hubId: "h-2", iata: "MAN", name: "Manchester", city: "Manchester", countryCode: "GB", free: false, price: 380_000, runwayCategory: 1, annualPassengers: 28_000_000, taxPerFlight: 1_900, status: "CANCELLED", cancelReason: "wallet.insufficient_funds", activeAt: null })
    ]);
    renderPage();

    const dxb = await screen.findByTestId("hub-h-1");
    expect(within(dxb).getByRole("heading").textContent).toBe("DXB Dubai International");
    const facts = Object.fromEntries(Array.from(dxb.querySelectorAll("dt")).map((dt) => [dt.textContent, dt.nextElementSibling!.textContent]));
    expect(facts).toEqual({
      "Passengers / year": "87,000,000",
      "Accepted aircraft": "Categories 1–10",
      "Tax per flight": "4,850 cash",
      Routes: "3",
      "Total route km": "12,840 km",
      Price: "Free"
    });
    expect(within(dxb).getByText("Active")).toBeTruthy();

    const man = screen.getByTestId("hub-h-2");
    expect(man.textContent).toContain("Category 1");
    expect(man.textContent).toContain("380,000 cash");
    expect(within(man).getByText("Cancelled")).toBeTruthy();
    expect(within(man).getByText("Not enough cash to pay the hub price.")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Back to Home" }).getAttribute("href")).toBe("/");
  });

  it("offers Try again when the hubs cannot load", async () => {
    vi.spyOn(networkApi, "listHubs").mockRejectedValueOnce(new ApiError(500, "http.500", "Boom")).mockResolvedValue([hub()]);
    renderPage();
    expect((await screen.findByRole("alert")).textContent).toBe("Boom");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByTestId("hub-h-1")).toBeTruthy();
  });
});

describe("HubsPage: buy another hub", () => {
  it("shows the quoted hub price, confirms, then polls the pending hub until it is ACTIVE", async () => {
    const pendingLhr = hub({ hubId: "h-2", iata: "LHR", name: "Heathrow", status: "PENDING_PAYMENT", free: false, price: 890_000, activeAt: null });
    const list = vi
      .spyOn(networkApi, "listHubs")
      .mockResolvedValueOnce([hub()])
      .mockResolvedValueOnce([hub(), pendingLhr])
      .mockResolvedValue([hub(), { ...pendingLhr, status: "ACTIVE", activeAt: "2026-12-12T10:05:00Z" }]);
    const quote = vi.spyOn(networkApi, "quoteHub").mockImplementation(async (iata) => hubQuote(iata, iata === "LHR" ? 890_000 : 510_000));
    const buy = vi.spyOn(networkApi, "buyHub").mockResolvedValue({ hubId: "h-2", status: "PENDING_PAYMENT", price: 890_000 });
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Buy another hub" }));
    expect(screen.getByRole("heading", { name: "Buy another hub", level: 2 })).toBeTruthy();
    await browseToUk();
    await waitFor(() => expect(screen.getByTestId("airport-LHR").textContent).toContain("890,000"));
    expect(quote).not.toHaveBeenCalledWith("DXB");
    fireEvent.click(screen.getByRole("button", { name: "Choose Heathrow (LHR)" }));

    const confirm = await screen.findByRole("group", { name: "Confirm the hub" });
    expect(confirm.textContent).toContain("Buy LHR as a hub for 890,000 cash?");
    fireEvent.click(within(confirm).getByRole("button", { name: "Buy this hub" }));

    await waitFor(() => expect(buy).toHaveBeenCalledWith("LHR"));
    expect(await screen.findByText(/LHR is requested as a hub/)).toBeTruthy();
    const card = await screen.findByTestId("hub-h-2");
    expect(within(card).getByText("Awaiting payment")).toBeTruthy();
    expect(within(card).getByText(/Waiting for the payment/)).toBeTruthy();

    await tick(1500);
    await tick(1500);
    await waitFor(() => expect(within(screen.getByTestId("hub-h-2")).getByText("Active")).toBeTruthy());
    expect(list.mock.calls.length).toBeGreaterThanOrEqual(3);
  });

  it("explains network.hub_exists in plain words", async () => {
    vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
    vi.spyOn(networkApi, "quoteHub").mockImplementation(async (iata) => hubQuote(iata, 510_000));
    vi.spyOn(networkApi, "buyHub").mockRejectedValue(new ApiError(409, "network.hub_exists", "raw"));
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Buy another hub" }));
    await browseToUk();
    fireEvent.click(screen.getByRole("button", { name: "Choose Gatwick (LGW)" }));
    fireEvent.click(await screen.findByRole("button", { name: "Buy this hub" }));

    expect((await screen.findByRole("alert")).textContent).toBe("You already have a hub at this airport.");
  });
});
