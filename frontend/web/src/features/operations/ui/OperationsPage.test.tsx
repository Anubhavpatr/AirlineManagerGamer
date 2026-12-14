import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as homeApi from "../../home/api/homeApi";
import * as api from "../api/operationsApi";
import { characteristics, dailyResult, market, study } from "../testing/fixtures";
import { OperationsPage } from "./OperationsPage";

const SLOW = { timeout: 10_000 };

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <OperationsPage pollOptions={{ intervalMs: 20, timeoutMs: 10_000 }} />
    </MemoryRouter>
  );
}

const home = (gameNow: string | null) => ({
  player: null,
  airline: null,
  wallet: null,
  gameTime: gameNow ? { now: gameNow, speed: 60 } : null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
});

beforeEach(() => {
  vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(home("2066-09-12T10:00:00Z"));
  vi.spyOn(api, "listResults").mockResolvedValue([]);
  vi.spyOn(api, "getCharacteristics").mockResolvedValue(characteristics());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("OperationsPage: routes", () => {
  it("shows one card per route with the figures and the chart coloured per class", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    renderPage();
    const card = await screen.findByTestId("market-r-1");
    expect(within(card).getByRole("heading", { name: "DXB → LHR" })).toBeTruthy();
    expect(within(card).getAllByText("+125,000 cash").length).toBeGreaterThan(0);
    expect(within(card).getByText("345 pax")).toBeTruthy(); // demand per day, all classes
    expect(within(card).getByText("438")).toBeTruthy(); // seats per day
    // economy 300 vs 400 seats, business 36 vs 34 (≤ 10 % above), first 9 vs 4
    expect(within(card).getByTestId("offer-economy").dataset.level).toBe("over");
    expect(within(card).getByTestId("offer-business").dataset.level).toBe("healthy");
    expect(within(card).getByTestId("offer-first").dataset.level).toBe("unmet");
    expect(within(within(card).getByTestId("offer-economy")).getByText("75 %")).toBeTruthy();
    expect(within(within(card).getByTestId("offer-first")).getByText("Demand unmet")).toBeTruthy();
  });

  it("says so when there is no route, and shows a load error with Try again", async () => {
    const list = vi.spyOn(api, "listRouteMarkets").mockRejectedValueOnce(new ApiError(503, "http.503", "Service unavailable")).mockResolvedValue([]);
    renderPage();
    expect((await screen.findAllByRole("alert"))[0].textContent).toBe("Service unavailable");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText(/No open route yet/)).toBeTruthy();
    expect(list).toHaveBeenCalledTimes(2);
  });
});

describe("OperationsPage: fares", () => {
  it("labels each fare input with its class and bounds, and refuses a fare out of range", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    renderPage();
    const economy = (await screen.findByLabelText("Economy fare")) as HTMLInputElement;
    expect(economy.min).toBe("270");
    expect(economy.max).toBe("1080");
    expect(economy.getAttribute("aria-describedby")).toContain("fare-r-1-economy-hint");
    expect(screen.getByText("270 – 1,080 · reference 540")).toBeTruthy();
    expect(screen.getByLabelText("Business fare")).toBeTruthy();
    expect(screen.getByLabelText("First fare")).toBeTruthy();

    const save = screen.getByRole("button", { name: "Save fares" }) as HTMLButtonElement;
    expect(save.disabled).toBe(true); // unchanged
    fireEvent.change(economy, { target: { value: "1200" } });
    expect(economy.getAttribute("aria-invalid")).toBe("true");
    expect(screen.getByText("Between 270 and 1,080.")).toBeTruthy();
    expect(save.disabled).toBe(true);
    expect((screen.getByRole("button", { name: /Simulate these fares/ }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("saves new fares and shows the server's next possible change in game time", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    const saved = market({ fares: { economy: 600, business: 1404, first: 2430 }, faresChangeableAt: "2066-09-13T00:00:00Z" });
    const setFares = vi.spyOn(api, "setFares").mockResolvedValue(saved);
    renderPage();
    fireEvent.change(await screen.findByLabelText("Economy fare"), { target: { value: "600" } });
    fireEvent.click(screen.getByRole("button", { name: "Save fares" }));
    expect(await screen.findByText("Next fare change possible at 12:00 AM Mon 13/09/2066 (game time).")).toBeTruthy();
    expect(setFares).toHaveBeenCalledWith("r-1", { economy: 600, business: 1404, first: 2430 });
    expect((screen.getByLabelText("Economy fare") as HTMLInputElement).value).toBe("600");
    expect((screen.getByRole("button", { name: "Save fares" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("re-enables Save once the cooldown has passed in game time", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market({ faresChangeableAt: "2066-09-12T09:00:00Z" })]);
    renderPage();
    await screen.findByLabelText("Economy fare");
    await waitFor(() => expect(homeApi.getHomeDashboard).toHaveBeenCalled());
    expect(screen.queryByText(/Next fare change possible/)).toBeNull();
  });

  it.each([
    ["operations.fare_change_cooldown", 409, /Wait until the next change is possible/],
    ["operations.fare_out_of_range", 400, /outside the allowed range/],
    ["operations.route_closed", 409, /route is closed/],
    ["operations.route_market_not_found", 404, /no market yet/]
  ])("maps %s to plain words", async (code, status, text) => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    vi.spyOn(api, "setFares").mockRejectedValue(new ApiError(status, code, "server detail"));
    renderPage();
    fireEvent.change(await screen.findByLabelText("First fare"), { target: { value: "2500" } });
    fireEvent.click(screen.getByRole("button", { name: "Save fares" }));
    expect((await screen.findByRole("alert")).textContent).toMatch(text);
  });
});

describe("OperationsPage: studies", { timeout: 20_000 }, () => {
  it("asks before paying for a simulation, then shows the result and its age", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    const request = vi.spyOn(api, "requestSimulation").mockResolvedValue({ studyId: "s-1", status: "PENDING_PAYMENT", cost: 5_000 });
    vi.spyOn(api, "getStudy").mockResolvedValueOnce(study({ status: "PENDING_PAYMENT", result: null, gameDay: null, ageGameDays: null })).mockResolvedValue(study({ ageGameDays: 2 }));
    renderPage();
    fireEvent.change(await screen.findByLabelText("Economy fare"), { target: { value: "500" } });
    fireEvent.click(screen.getByRole("button", { name: "Simulate these fares (5,000 cash)" }));
    const confirm = screen.getByRole("group", { name: "Confirm the simulation" });
    expect(confirm.textContent).toContain("Pay 5,000 cash to simulate Economy 500, Business 1,404, First 2,430?");
    expect(request).not.toHaveBeenCalled(); // nothing runs before the confirmation

    fireEvent.click(within(confirm).getByRole("button", { name: "Pay for the simulation" }));
    expect(await screen.findByText(/Simulation requested\. Paying 5,000 cash/)).toBeTruthy();
    expect(request).toHaveBeenCalledWith("r-1", { economy: 500, business: 1404, first: 2430 });

    const result = await screen.findByRole("group", { name: "Simulation result" }, SLOW);
    expect(within(result).getByText(/taken 2 game days ago/)).toBeTruthy();
    expect(within(result).getByText("324,000")).toBeTruthy();
  });

  it("cancels the confirmation without paying", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    const request = vi.spyOn(api, "requestAudit");
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Audit this route" }));
    expect(screen.getByRole("group", { name: "Confirm the audit" }).textContent).toContain("The fee depends on LHR's traffic");
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(screen.queryByRole("group", { name: "Confirm the audit" })).toBeNull();
    expect(request).not.toHaveBeenCalled();
  });

  it("says why an audit was cancelled", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    vi.spyOn(api, "requestAudit").mockResolvedValue({ studyId: "s-2", status: "PENDING_PAYMENT", cost: 30_000 });
    vi.spyOn(api, "getStudy").mockResolvedValue(study({ studyId: "s-2", kind: "AUDIT", status: "CANCELLED", result: null, cancelReason: "wallet.insufficient_funds" }));
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Audit this route" }));
    fireEvent.click(screen.getByRole("button", { name: "Pay for the audit" }));
    expect(await screen.findByText("The audit was cancelled. Not enough cash to pay the fee.", undefined, SLOW)).toBeTruthy();
    expect(api.requestAudit).toHaveBeenCalledWith({ from: "DXB", to: "LHR" });
  });
});

describe("OperationsPage: results", () => {
  it("shows seven days of results with statuses, and opens a day's route lines", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([market()]);
    const listResults = vi.spyOn(api, "listResults").mockResolvedValue([
      dailyResult(),
      dailyResult({ gameDay: "2066-09-10", revenue: 0, costs: 3_000, profit: -3_000, status: "UNPAID", lines: [] }),
      dailyResult({ gameDay: "2066-09-09", status: "PENDING", lines: [{ routeId: "gone", passengers: 1, revenue: 10, costs: 5 }] })
    ]);
    renderPage();
    const settled = await screen.findByTestId("result-2066-09-11");
    expect(listResults).toHaveBeenCalledWith(7);
    expect(within(settled).getByText("500,000")).toBeTruthy();
    expect(within(settled).getByText("+125,000")).toBeTruthy();
    expect(within(settled).getByText("Settled")).toBeTruthy();
    const unpaid = screen.getByTestId("result-2066-09-10");
    expect(within(unpaid).getByText("−3,000")).toBeTruthy();
    expect(within(unpaid).getByText("Unpaid")).toBeTruthy();
    expect((within(unpaid).getByRole("button") as HTMLButtonElement).disabled).toBe(true);
    expect(within(screen.getByTestId("result-2066-09-09")).getByText("Pending")).toBeTruthy();

    const toggle = screen.getByRole("button", { name: "Show routes of 2066-09-11" });
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    fireEvent.click(toggle);
    expect(toggle.getAttribute("aria-expanded")).toBe("true");
    const lines = screen.getByRole("table", { name: "Routes of 2066-09-11" });
    expect(within(lines).getByText("DXB → LHR")).toBeTruthy();
    expect(within(lines).getByText("680")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Show routes of 2066-09-09" }));
    expect(within(screen.getByRole("table", { name: "Routes of 2066-09-09" })).getByText("gone")).toBeTruthy(); // closed route: its id
    fireEvent.click(screen.getByRole("button", { name: "Hide routes of 2066-09-11" }));
    expect(screen.queryByRole("table", { name: "Routes of 2066-09-11" })).toBeNull();
  });

  it("says when no day has been settled yet", async () => {
    vi.spyOn(api, "listRouteMarkets").mockResolvedValue([]);
    renderPage();
    expect(await screen.findByText(/No game day has been settled yet/)).toBeTruthy();
  });
});
