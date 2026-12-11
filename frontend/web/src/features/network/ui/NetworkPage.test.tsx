import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../api/networkApi";
import { RouteView } from "../api/networkApi";
import * as worldApi from "../api/worldApi";
import { Airport } from "../api/worldApi";
import { NetworkPage } from "./NetworkPage";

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
  render(
    <MemoryRouter>
      <NetworkPage onNavigateHome={onNavigateHome} searchDebounceMs={0} pollOptions={{ intervalMs: 20, timeoutMs: 200 }} />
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
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("NetworkPage: new route form", () => {
  it("has labelled airport pickers that search as you type and show IATA, name and city", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderPage();

    const from = screen.getByRole("combobox", { name: "From" });
    expect(screen.getByRole("combobox", { name: "To" })).toBeTruthy();
    fireEvent.focus(from);
    fireEvent.change(from, { target: { value: "dubai" } });

    const options = await screen.findAllByRole("option");
    expect(options.map((o) => o.textContent)).toEqual(["DWCAl Maktoum InternationalDubai, AE", "DXBDubai InternationalDubai, AE"]);
    expect(from.getAttribute("aria-expanded")).toBe("true");
    expect(worldApi.searchAirports).toHaveBeenLastCalledWith("dubai");
  });

  it("picks with the keyboard", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderPage();
    const from = screen.getByRole("combobox", { name: "From" });
    fireEvent.focus(from);
    fireEvent.change(from, { target: { value: "dubai" } });
    await screen.findAllByRole("option");

    fireEvent.keyDown(from, { key: "ArrowDown" });
    fireEvent.keyDown(from, { key: "ArrowDown" });
    expect(from.getAttribute("aria-activedescendant")).toBe("route-from-option-DXB");
    fireEvent.keyDown(from, { key: "Enter" });

    expect((from as HTMLInputElement).value).toBe("DXB · Dubai International, Dubai");
    expect(from.getAttribute("aria-expanded")).toBe("false");
  });

  it("asks for both airports before sending anything", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    const open = vi.spyOn(networkApi, "openRoute");
    renderPage();

    fireEvent.click(screen.getByRole("button", { name: "Open route" }));

    expect(await screen.findByText("Choose an origin airport.")).toBeTruthy();
    expect(screen.getByText("Choose a destination airport.")).toBeTruthy();
    expect(screen.getByRole("combobox", { name: "From" }).getAttribute("aria-invalid")).toBe("true");
    expect(document.activeElement).toBe(screen.getByRole("combobox", { name: "From" }));
    expect(open).not.toHaveBeenCalled();
  });

  it("does not let the same airport be picked twice", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    renderPage();
    await pick("From", "dubai", "DXB");

    const to = screen.getByRole("combobox", { name: "To" });
    fireEvent.focus(to);
    fireEvent.change(to, { target: { value: "dubai" } });
    const dxb = await screen.findByRole("option", { name: /^DXB/ });
    expect(dxb.getAttribute("aria-disabled")).toBe("true");
    expect(dxb.textContent).toContain("already the origin");

    fireEvent.click(dxb);
    expect((to as HTMLInputElement).value).toBe("dubai");
  });

  it("requests the route, shows the server's cost, and polls it from PENDING_PAYMENT to ACTIVE", async () => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    const open = vi.spyOn(networkApi, "openRoute").mockResolvedValue({ routeId: "r-9", status: "PENDING_PAYMENT", cost: 1_250_000 });
    const pending = route({ routeId: "r-9", status: "PENDING_PAYMENT", openedAt: null, requestedAt: "2026-12-11T10:00:00Z" });
    vi.spyOn(networkApi, "getRoute").mockResolvedValueOnce(pending).mockResolvedValue({ ...pending, status: "ACTIVE", openedAt: "2026-12-11T10:00:02Z" });
    renderPage();
    expect(screen.queryByText(/Opening cost:/)).toBeNull(); // no price before the server names one

    await pick("From", "dubai", "DXB");
    await pick("To", "lon", "LHR");
    fireEvent.click(screen.getByRole("button", { name: "Open route" }));

    expect(open).toHaveBeenCalledWith({ from: "DXB", to: "LHR" });
    expect(await screen.findByText(/Route DXB → LHR requested\. Opening cost: 1,250,000 cash/)).toBeTruthy();
    const card = await screen.findByTestId("route-r-9");
    expect(within(card).getByText("Awaiting payment")).toBeTruthy();

    await waitFor(() => expect(within(screen.getByTestId("route-r-9")).getByText("Active")).toBeTruthy());
    expect((screen.getByRole("combobox", { name: "From" }) as HTMLInputElement).value).toBe("");
  });

  it.each([
    ["network.same_airport", 400, "Origin and destination must be two different airports."],
    ["network.airport_not_found", 404, "One of these airports is not part of the game world. Pick it again from the list."],
    ["network.route_exists", 409, "You already fly, or have requested, a route between these two airports."]
  ])("explains %s in plain words", async (code, status, message) => {
    vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
    vi.spyOn(networkApi, "openRoute").mockRejectedValue(new ApiError(status, code, "raw detail"));
    renderPage();
    await pick("From", "dubai", "DXB");
    await pick("To", "lon", "LHR");
    fireEvent.click(screen.getByRole("button", { name: "Open route" }));

    const alert = await screen.findByText(message);
    expect(alert.closest("[role=alert]")).toBeTruthy();
    expect(screen.queryByText("raw detail")).toBeNull();
  });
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
