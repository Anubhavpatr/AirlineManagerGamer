import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as homeApi from "../../home/api/homeApi";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import * as api from "../api/cargoApi";
import { cargoKeys } from "../model/queryKeys";
import { cargo, cargoDay, cargoRoute, cargoServices } from "../testing/fixtures";
import { CargoPage } from "./CargoPage";

const TOMORROW = "2066-12-13T00:00:00Z";

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <CargoPage />
    </MemoryRouter>
  );
}

const service = (id: string) => screen.getByTestId(`service-${id}`);
const option = (id: string, label: string) => within(service(id)).getByRole("radio", { name: label }) as HTMLInputElement;
async function openRate() {
  fireEvent.click(await screen.findByRole("button", { name: "Change rate DXB to LHR" }));
  return screen.getByRole("form", { name: "Cargo rate DXB to LHR" });
}
const rateInput = (form: HTMLElement) => within(form).getByLabelText("Rate, cash per tonne") as HTMLInputElement;
const setButton = (form: HTMLElement) => within(form).getByRole("button", { name: "Set rate" }) as HTMLButtonElement;
const invalidated = (spy: { mock: { calls: unknown[][] } }) => spy.mock.calls.map(([f]) => JSON.stringify((f as { queryKey: unknown }).queryKey));

beforeEach(() => {
  vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue({
    player: null,
    airline: null,
    wallet: null,
    gameTime: { now: "2066-12-12T10:00:00Z", speed: 60 },
    routes: [],
    badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
  });
  vi.spyOn(api, "getCargo").mockResolvedValue(cargo());
  vi.spyOn(api, "getCargoServices").mockResolvedValue(cargoServices());
  vi.spyOn(api, "listCargoResults").mockResolvedValue([]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("CargoPage: locked", () => {
  it("links to Research and reads nothing else", async () => {
    vi.spyOn(api, "getCargo").mockResolvedValue(cargo({ unlocked: false }));
    renderPage();
    const locked = await screen.findByTestId("cargo-locked");
    expect(within(locked).getByRole("link", { name: "Go to Research" }).getAttribute("href")).toBe("/research");
    expect(screen.queryByRole("table")).toBeNull();
    expect(api.getCargoServices).not.toHaveBeenCalled();
    expect(api.listCargoResults).not.toHaveBeenCalled();
  });

  it("shows a load error with Try again", async () => {
    vi.spyOn(api, "getCargo").mockRejectedValueOnce(new ApiError(503, "http.503", "Service unavailable")).mockResolvedValue(cargo());
    renderPage();
    expect((await screen.findByRole("alert")).textContent).toBe("Service unavailable");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByTestId("cargo-route-r-1")).toBeTruthy();
  });
});

describe("CargoPage: characteristics and penalty", () => {
  it("shows both characteristics as meters with their effect in words, and no warning at 0", async () => {
    vi.spyOn(api, "getCargo").mockResolvedValue(cargo({ characteristics: { TRANSIT: 530, COVERAGE: 450 } }));
    renderPage();
    expect((await screen.findByRole("meter", { name: "Transit" })).getAttribute("aria-valuetext")).toBe("530 of 1,000: +0.6 % revenue");
    expect(screen.getByRole("meter", { name: "Coverage" }).getAttribute("aria-valuetext")).toBe("450 of 1,000: −1 % demand");
    expect(screen.queryByTestId("cargo-penalty")).toBeNull();
  });

  it("warns about the passenger demand lost above 0", async () => {
    vi.spyOn(api, "getCargo").mockResolvedValue(cargo({ passengerDemandPenaltyBp: 100 }));
    renderPage();
    const warning = await screen.findByTestId("cargo-penalty");
    expect(warning.getAttribute("role")).toBe("alert");
    expect(warning.textContent).toContain("by 1 %");
  });

  it("copes with no game day and no route", async () => {
    vi.spyOn(api, "getCargo").mockResolvedValue(cargo({ gameDay: null, routes: [] }));
    renderPage();
    expect(await screen.findByText(/The game clock has not started yet/)).toBeTruthy();
    expect(screen.getByRole("link", { name: "Network page" }).getAttribute("href")).toBe("/network");
  });
});

describe("CargoPage: markets and rates", () => {
  it("shows each route's market, and the next rate when one is pending", async () => {
    vi.spyOn(api, "getCargo").mockResolvedValue(cargo({ routes: [cargoRoute({ nextRate: 700, rateChangeableAt: TOMORROW }), cargoRoute({ routeId: "r-2", to: "CAI", distanceKm: 999, freighters: 0, capacityPerDay: 0 })] }));
    renderPage();
    const row = await screen.findByTestId("cargo-route-r-1");
    for (const text of ["DXB → LHR", "4,000 km and more", "140 t a day", "60 t a day", "700 from the next game day"]) expect(row.textContent).toContain(text);
    const other = screen.getByTestId("cargo-route-r-2");
    expect(other.textContent).toContain("Under 1,000 km");
    expect(within(other).getByRole("link", { name: "None: assign one" }).getAttribute("href")).toBe("/fleet");
  });

  it("previews the demand as the rate changes and keeps it in range", async () => {
    renderPage();
    const form = await openRate();
    const input = rateInput(form);
    expect([input.value, input.min, input.max]).toEqual(["609", "305", "1218"]);
    expect(setButton(form).disabled).toBe(true); // unchanged
    const preview = () => within(form).getByTestId("cargo-preview-r-1").textContent;
    // At the reference: 140 t demand, capped at 60 t each way, 120 × 609.
    expect(preview()).toContain("140 t each way");
    expect(preview()).toContain("73,080 cash");
    fireEvent.change(input, { target: { value: "1000" } });
    // 20,000 − floor(10,000 × 1,000 / 609) = 3,580 bp → 50 t each way, 100 t, 100,000 cash.
    expect(preview()).toContain("50 t each way");
    expect(preview()).toContain("100,000 cash");
    fireEvent.change(input, { target: { value: "1219" } });
    expect(within(form).getByText("Between 305 and 1,218.")).toBeTruthy();
    expect(input.getAttribute("aria-invalid")).toBe("true");
    expect(within(form).queryByTestId("cargo-preview-r-1")).toBeNull();
    expect(setButton(form).disabled).toBe(true);
  });

  it("saves the rate, shows it as the next rate and invalidates cargo, characteristics and Home", async () => {
    const put = vi.spyOn(api, "setCargoRate").mockResolvedValue(cargoRoute({ nextRate: 700, rateChangeableAt: TOMORROW }));
    const { client } = renderPage();
    const invalidate = vi.spyOn(client, "invalidateQueries");
    const form = await openRate();
    fireEvent.change(rateInput(form), { target: { value: "700" } });
    fireEvent.submit(form);
    expect(await screen.findByText("Rate of DXB → LHR changed. It applies from the next game day.")).toBeTruthy();
    expect(put).toHaveBeenCalledWith("r-1", 700);
    expect(screen.getByTestId("cargo-route-r-1").textContent).toContain("700 from the next game day");
    const keys = invalidated(invalidate);
    for (const key of [cargoKeys.overview(), cargoKeys.services(), operationsKeys.characteristics(), homeKeys.all]) expect(keys).toContain(JSON.stringify(key));
    expect(rateInput(form).disabled).toBe(true); // in its cooldown now
    expect(within(form).getByRole("status").textContent).toContain("13/12/2066 (game time)");
  });

  it("does not lock once game time has passed the cooldown", async () => {
    vi.spyOn(api, "getCargo").mockResolvedValue(cargo({ routes: [cargoRoute({ rateChangeableAt: "2066-12-12T09:00:00Z" })] }));
    renderPage();
    const form = await openRate();
    expect(rateInput(form).disabled).toBe(false);
  });

  it.each([
    ["cargo.not_unlocked", 409, "Cargo is not unlocked yet. Finish the cargo option in Research first."],
    ["cargo.route_not_found", 404, "This route has no cargo market any more. The page has been refreshed."],
    ["cargo.rate_out_of_range", 400, "The rate is outside the allowed range: between half and twice the reference rate."],
    ["cargo.rate_change_cooldown", 409, "The cargo rate of this route was changed recently. Wait until the next change is possible."]
  ])("maps %s to words", async (code, status, text) => {
    vi.spyOn(api, "setCargoRate").mockRejectedValue(new ApiError(status, code, "raw", { changeableAt: TOMORROW }));
    renderPage();
    const form = await openRate();
    fireEvent.change(rateInput(form), { target: { value: "700" } });
    fireEvent.click(setButton(form));
    expect((await within(form).findByRole("alert")).textContent).toBe(text);
    // Only the cooldown locks the form, until its changeableAt.
    expect(rateInput(form).disabled).toBe(code === "cargo.rate_change_cooldown");
  });
});

describe("CargoPage: services", () => {
  it("shows the six services in two groups with five settings, effects and locks that link to Research", async () => {
    vi.spyOn(api, "getCargoServices").mockResolvedValue(cargoServices({ COLD_CHAIN: { premiumUnlocked: true, setting: 1 } }));
    renderPage();
    for (const [group, title] of [["HANDLING", "Handling"], ["COMMERCIAL", "Commercial"]] as const) {
      const section = await screen.findByTestId(`cargo-group-${group}`);
      expect(within(section).getByRole("heading", { name: title })).toBeTruthy();
      expect(within(section).getAllByRole("radiogroup")).toHaveLength(3);
    }
    expect(within(service("BONDED_WAREHOUSE")).getAllByRole("radio")).toHaveLength(5);
    const hint = document.getElementById(option("BONDED_WAREHOUSE", "+1 Premium").getAttribute("aria-describedby")!)!;
    expect(hint.textContent).toBe("Coverage +40, +1 cash per tonne, passenger demand −1 %");
    expect(option("PRIORITY_RAMP", "+2 Premium+").disabled).toBe(true);
    const links = within(service("PRIORITY_RAMP")).getAllByRole("link", { name: /Unlock in Research/ });
    expect(links.map((l) => l.getAttribute("href"))).toEqual(["/research", "/research"]);
    expect(option("COLD_CHAIN", "+2 Premium+").disabled).toBe(false);
    expect(screen.getByTestId("cargo-service-cost").textContent).toBe("1 cash");
  });

  it("applies a setting, shows it pending and invalidates cargo, characteristics and Home", async () => {
    const answer = cargoServices({ PRIORITY_RAMP: { nextSetting: 1, effectiveFrom: "2066-12-13", changeableAt: TOMORROW } });
    const put = vi.spyOn(api, "changeCargoService").mockResolvedValue(answer);
    const { client } = renderPage();
    const invalidate = vi.spyOn(client, "invalidateQueries");
    await screen.findByTestId("service-PRIORITY_RAMP");
    fireEvent.click(option("PRIORITY_RAMP", "+1 Premium"));
    fireEvent.click(within(service("PRIORITY_RAMP")).getByRole("button", { name: "Apply" }));
    expect(await screen.findByText("Priority ramp changed. The new setting applies from the next game day.")).toBeTruthy();
    expect(put).toHaveBeenCalledWith("PRIORITY_RAMP", 1);
    expect(screen.getByTestId("service-PRIORITY_RAMP-pending").textContent).toBe("From 13/12/2066: +1 Premium.");
    expect(option("PRIORITY_RAMP", "0 Standard").closest("fieldset")!.disabled).toBe(true);
    const keys = invalidated(invalidate);
    for (const key of [cargoKeys.overview(), cargoKeys.services(), operationsKeys.characteristics(), homeKeys.all]) expect(keys).toContain(JSON.stringify(key));
  });

  it.each([
    ["cargo.not_unlocked", 409, "Cargo is not unlocked yet. Finish the cargo option in Research first."],
    ["cargo.unknown_service", 404, "This cargo service does not exist any more. The page has been refreshed."],
    ["cargo.invalid_setting", 400, "Pick one of the five settings, from −2 to +2."],
    ["cargo.setting_locked", 409, "This setting is locked. Finish its cargo research first."],
    ["cargo.service_change_cooldown", 409, "This cargo service was changed recently. Wait until the next change is possible."]
  ])("maps %s to words", async (code, status, text) => {
    vi.spyOn(api, "changeCargoService").mockRejectedValue(new ApiError(status, code, "raw", { changeableAt: TOMORROW }));
    renderPage();
    await screen.findByTestId("service-RATE_DESK");
    fireEvent.click(option("RATE_DESK", "−1 Budget"));
    fireEvent.click(within(service("RATE_DESK")).getByRole("button", { name: "Apply" }));
    expect((await within(service("RATE_DESK")).findByRole("alert")).textContent).toBe(text);
    expect(option("RATE_DESK", "0 Standard").closest("fieldset")!.disabled).toBe(code === "cargo.service_change_cooldown");
  });
});

describe("CargoPage: results", () => {
  it("shows seven days with the three statuses in words", async () => {
    const list = vi.spyOn(api, "listCargoResults").mockResolvedValue([
      cargoDay({ gameDay: "2066-12-11", status: "PENDING" }),
      cargoDay({ gameDay: "2066-12-10" }),
      cargoDay({ gameDay: "2066-12-09", status: "UNPAID", tonnes: 0, revenue: 0, flightCosts: 16_776, serviceCost: 0, net: -16_776 })
    ]);
    renderPage();
    const settled = await screen.findByTestId("cargo-day-2066-12-10");
    expect(list).toHaveBeenCalledWith(7);
    for (const text of ["120", "73,080", "16,776", "+56,184", "Settled"]) expect(settled.textContent).toContain(text);
    expect(screen.getByTestId("cargo-day-2066-12-11").textContent).toContain("Being paid");
    expect(screen.getByTestId("cargo-day-2066-12-09").textContent).toContain("−16,776Unpaid");
    expect(screen.getByText(/Unpaid: you did not have the cash/)).toBeTruthy();
  });

  it("says so when nothing is settled, and maps cargo.invalid_days without hiding the rest", async () => {
    renderPage();
    expect(await screen.findByText(/No cargo day has been settled yet/)).toBeTruthy();
    cleanup();
    vi.spyOn(api, "listCargoResults").mockRejectedValue(new ApiError(400, "cargo.invalid_days", "raw"));
    renderPage();
    await waitFor(() => expect(screen.getByRole("alert").textContent).toBe("Cargo results can be shown for 1 to 14 game days."));
    expect(screen.getByTestId("cargo-route-r-1")).toBeTruthy();
  });
});
