import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../api/networkApi";
import { RouteView } from "../api/networkApi";
import * as worldApi from "../api/worldApi";
import { Airport } from "../api/worldApi";
import { NetworkPage } from "./NetworkPage";
import { hub } from "../testing/fixtures";
import { renderWithClient } from "../../../shared/testing/render";

const airport = (iata: string, name: string, city: string, countryCode: string): Airport => ({
  iata,
  name,
  city,
  countryCode,
  latitude: 0,
  longitude: 0,
  runwayMeters: 3000
});
const DXB = airport("DXB", "Dubai International", "Dubai", "AE");
const DWC = airport("DWC", "Al Maktoum International", "Dubai", "AE");
const LHR = airport("LHR", "Heathrow", "London", "GB");
const AIRPORTS = [DWC, DXB, LHR];

const route = (overrides: Partial<RouteView>): RouteView => ({
  routeId: "r-1",
  from: "DXB",
  to: "LHR",
  status: "ACTIVE",
  cost: 1_250_000,
  distanceKm: 5_492,
  cancelReason: null,
  requestedAt: "2026-12-10T10:00:00Z",
  openedAt: "2026-12-10T10:00:01Z",
  ...overrides
});

function mockWorld() {
  return vi.spyOn(worldApi, "searchAirports").mockImplementation(async (q) => {
    const needle = q.toLowerCase();
    return AIRPORTS.filter((a) => `${a.iata} ${a.name} ${a.city}`.toLowerCase().includes(needle));
  });
}

function renderPage(onNavigateHome = vi.fn()) {
  renderWithClient(
    <MemoryRouter>
      <NetworkPage onNavigateHome={onNavigateHome} pollOptions={{ intervalMs: 20, timeoutMs: 200 }} />
    </MemoryRouter>
  );
  return onNavigateHome;
}

async function pick(label: "From" | "To", query: string, iata: string) {
  const input = screen.getByRole("combobox", { name: label });
  fireEvent.focus(input);
  fireEvent.change(input, { target: { value: query } });
  fireEvent.click(await screen.findByRole("option", { name: new RegExp(`^${iata}`) }));
}

beforeEach(() => {
  mockWorld();
  vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("NetworkPage: route list and closing", () => {
  it("shows each status with a badge, the cancel reason in words, and Close only on ACTIVE routes", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([
      route({ routeId: "a", status: "ACTIVE", requestedAt: "2026-12-11T09:00:00Z" }),
      route({ routeId: "c", from: "JFK", status: "CANCELLED", cancelReason: "wallet.insufficient_funds", openedAt: null, distanceKm: null }),
      route({ routeId: "t", from: "SIN", status: "CANCELLED", cancelReason: "network.payment_timeout", openedAt: null }),
      route({ routeId: "x", from: "CDG", status: "CLOSED" })
    ]);
    renderPage();

    const active = await screen.findByTestId("route-a");
    expect(screen.getByRole("heading", { name: "Your routes (4)" })).toBeTruthy();
    expect(within(active).getByText("Active")).toBeTruthy();
    expect(within(active).getByText("5,492 km")).toBeTruthy();
    expect(within(active).getByText("1,250,000 cash")).toBeTruthy();
    expect(within(active).getByRole("button", { name: "Close route DXB to LHR" })).toBeTruthy();

    const cancelled = screen.getByTestId("route-c");
    expect(within(cancelled).getByText("Cancelled")).toBeTruthy();
    expect(within(cancelled).getByText("Not enough cash to pay the opening cost.")).toBeTruthy();
    expect(within(cancelled).getByText("—")).toBeTruthy();
    expect(within(screen.getByTestId("route-t")).getByText("The payment was not confirmed in time.")).toBeTruthy();
    expect(within(screen.getByTestId("route-x")).getByText("Closed")).toBeTruthy();
    for (const id of ["c", "t", "x"]) expect(within(screen.getByTestId(`route-${id}`)).queryByRole("button")).toBeNull();
  });

  it("closes an ACTIVE route after confirmation", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([route({})]);
    const close = vi.spyOn(networkApi, "closeRoute").mockResolvedValue(undefined);
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Close route DXB to LHR" }));
    expect(screen.getByText(/The opening cost is not refunded/)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Keep route" }));
    expect(close).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Close route DXB to LHR" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, close it" }));

    await waitFor(() => expect(within(screen.getByTestId("route-r-1")).getByText("Closed")).toBeTruthy());
    expect(close).toHaveBeenCalledWith("r-1");
    expect(within(screen.getByTestId("route-r-1")).queryByRole("button")).toBeNull();
  });

  it("explains network.route_not_active and shows the server's current status", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([route({})]);
    vi.spyOn(networkApi, "closeRoute").mockRejectedValue(new ApiError(409, "network.route_not_active", "Route r-1 is CLOSED"));
    vi.spyOn(networkApi, "getRoute").mockResolvedValue(route({ status: "CLOSED" }));
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Close route DXB to LHR" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, close it" }));

    const card = screen.getByTestId("route-r-1");
    expect(await within(card).findByText(/Only active routes can be closed/)).toBeTruthy();
    await waitFor(() => expect(within(card).getByText("Closed")).toBeTruthy());
  });

  it("says 'still processing' when the payment takes too long, and can check again", async () => {
    const pending = route({ status: "PENDING_PAYMENT", openedAt: null });
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([pending]);
    const get = vi.spyOn(networkApi, "getRoute").mockResolvedValue(pending);
    renderPage();

    expect(await screen.findByText(/Waiting for the payment/)).toBeTruthy();
    expect(await screen.findByText(/Still processing/, {}, { timeout: 2000 })).toBeTruthy();

    get.mockResolvedValue(route({ status: "CANCELLED", cancelReason: "wallet.insufficient_funds", openedAt: null }));
    fireEvent.click(screen.getByRole("button", { name: "Check again" }));
    expect(await screen.findByText("Not enough cash to pay the opening cost.")).toBeTruthy();
  });

  it("offers Try again when the list cannot load", async () => {
    const list = vi.spyOn(networkApi, "listRoutes").mockRejectedValueOnce(new ApiError(500, "http.500", "Boom")).mockResolvedValue([]);
    renderPage();

    expect((await screen.findByRole("alert")).textContent).toBe("Boom");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText(/No routes yet/)).toBeTruthy();
    expect(list).toHaveBeenCalledTimes(2);
  });

  it("goes Home with what changed during the visit", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([route({})]);
    vi.spyOn(networkApi, "closeRoute").mockResolvedValue(undefined);
    const onNavigateHome = renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Close route DXB to LHR" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, close it" }));
    await screen.findByText("Closed");
    await act(async () => {
      fireEvent.click(screen.getByRole("link", { name: /Back to Home/ }));
    });

    expect(onNavigateHome).toHaveBeenCalledWith({ opened: [], closed: ["r-1"] });
  });
});

describe("NetworkPage: hubs", () => {
  it("shows 'You need a hub first' with a link to the free first hub when the player has no ACTIVE hub", async () => {
    vi.mocked(networkApi.listHubs).mockResolvedValue([hub({ status: "CANCELLED", cancelReason: "network.payment_timeout" })]);
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderPage();

    const notice = await screen.findByRole("region", { name: "You need a hub first" });
    expect(within(notice).getByRole("link", { name: "Choose your first hub (free)" }).getAttribute("href")).toBe("/hubs");
    expect(screen.queryByRole("link", { name: "Open a new route" })).toBeNull();
  });

  it("links to the route flow and the hubs page once there is an ACTIVE hub", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderPage();

    expect((await screen.findByRole("link", { name: "Open a new route" })).getAttribute("href")).toBe("/network/new");
    expect(screen.getByRole("link", { name: "Your hubs" }).getAttribute("href")).toBe("/hubs");
    expect(screen.getByText(/Routes start at your hub DXB/)).toBeTruthy();
    expect(screen.queryByText("You need a hub first")).toBeNull();
  });

  it("does not claim there is no hub when the hub list cannot be read", async () => {
    vi.mocked(networkApi.listHubs).mockRejectedValue(new ApiError(503, "http.503", "Down"));
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderPage();

    expect(await screen.findByRole("link", { name: "Open a new route" })).toBeTruthy();
    await screen.findByText(/No routes yet/);
    expect(screen.queryByText("You need a hub first")).toBeNull();
  });
});
