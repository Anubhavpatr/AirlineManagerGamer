import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../api/networkApi";
import { RouteView } from "../api/networkApi";
import * as worldApi from "../api/worldApi";
import { Airport } from "../api/worldApi";
import { useAirportSearch } from "../model/useAirportSearch";
import { useNetwork } from "../model/useNetwork";
import { NewRouteForm } from "./NewRouteForm";
import { RouteList } from "./RouteList";
import { renderWithClient } from "../../../shared/testing/render";

/**
 * NewRouteForm is no longer mounted by NetworkPage (routes start at a hub, ADR 0016); these tests
 * keep it covered while it stays in the tree, wired the way NetworkPage used to wire it.
 */
function FormHarness() {
  // Reads every 250 ms, so the pending state is still on screen when a test checks it, and a long
  // timeout (no test here waits for the give-up) so a loaded machine never gives up early.
  const network = useNetwork({ intervalMs: 250, timeoutMs: 10_000 });
  const fromSearch = useAirportSearch(0);
  const toSearch = useAirportSearch(0);
  return (
    <>
      <NewRouteForm fromSearch={fromSearch} toSearch={toSearch} onSubmit={network.open} />
      <RouteList routes={network.routes} slow={network.slow} closing={network.closing} closeErrors={{}} onClose={network.close} onRecheck={network.recheck} />
    </>
  );
}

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

function renderPage() {
  renderWithClient(
    <MemoryRouter>
      <FormHarness />
    </MemoryRouter>
  );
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

describe("NewRouteForm (retired from NetworkPage)", () => {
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

    await waitFor(() => expect(open).toHaveBeenCalledWith({ from: "DXB", to: "LHR" }));
    expect(await screen.findByText(/Route DXB → LHR requested\. Opening cost: 1,250,000 cash/)).toBeTruthy();
    const card = await screen.findByTestId("route-r-9");
    expect(within(card).getByText("Awaiting payment")).toBeTruthy();

    await waitFor(() => expect(within(screen.getByTestId("route-r-9")).getByText("Active")).toBeTruthy(), { timeout: 5_000 });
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
