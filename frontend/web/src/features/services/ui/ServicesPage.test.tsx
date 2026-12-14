import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as homeApi from "../../home/api/homeApi";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import * as api from "../api/servicesApi";
import { servicesKeys } from "../model/queryKeys";
import { catalogue, services } from "../testing/fixtures";
import { ServicesPage } from "./ServicesPage";

const GAME_NOW = "2066-12-12T10:00:00Z";
const home = (gameNow: string | null) => ({
  player: null,
  airline: null,
  wallet: null,
  gameTime: gameNow ? { now: gameNow, speed: 60 } : null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
});

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <ServicesPage />
    </MemoryRouter>
  );
}

const service = (id: string) => screen.getByTestId(`service-${id}`);
const option = (id: string, label: string) => within(service(id)).getByRole("radio", { name: label }) as HTMLInputElement;
const applyButton = (id: string) => within(service(id)).getByRole("button", { name: /Apply|Saving/ }) as HTMLButtonElement;

beforeEach(() => {
  vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(home(GAME_NOW));
  vi.spyOn(api, "getServiceCatalogue").mockResolvedValue(catalogue());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("ServicesPage: groups and controls", () => {
  it("shows the three groups with four services each, five labelled settings each, today's at 0", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services());
    renderPage();
    await screen.findByTestId("service-LOUNGES");
    for (const [group, title] of [["GROUND", "Ground"], ["CABIN", "Cabin"], ["PARTNERS", "Partners"]] as const) {
      const section = screen.getByTestId(`services-group-${group}`);
      expect(within(section).getByRole("heading", { level: 2, name: title })).toBeTruthy();
      expect(within(section).getAllByRole("radiogroup")).toHaveLength(4);
    }
    expect(within(service("LOUNGES")).getAllByRole("radio")).toHaveLength(5);
    expect(option("LOUNGES", "0 Standard").checked).toBe(true);
    expect(screen.getByTestId("service-LOUNGES-today").textContent).toBe("Today: 0 Standard");
    expect(screen.getByTestId("services-totals").textContent).toContain("every service is at its standard setting");
    expect(screen.getByTestId("services-cost").textContent).toBe("Cost per passenger: no extra cost");
  });

  it("shows each setting's preview from the catalogue", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services());
    renderPage();
    await waitFor(() => expect(option("LOUNGES", "+1 Premium").getAttribute("aria-describedby")).not.toBeNull());
    const hint = document.getElementById(option("LOUNGES", "+1 Premium").getAttribute("aria-describedby")!)!;
    expect(hint.textContent).toBe("Value for money −7, Comfort +14, +2 cash per passenger");
    const budget = document.getElementById(option("DESKS", "−1 Budget").getAttribute("aria-describedby")!)!;
    expect(budget.textContent).toBe("Value for money +6, Reliability −12, −1 cash per passenger");
  });

  it("locks ±2 without research, with a link to Research; unlocked ones are selectable", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services({ LOUNGES: { premiumUnlocked: true } }));
    renderPage();
    await screen.findByTestId("service-LOUNGES");
    expect(option("DESKS", "+2 Premium+").disabled).toBe(true);
    expect(option("DESKS", "−2 Budget+").disabled).toBe(true);
    const links = within(service("DESKS")).getAllByRole("link", { name: /Unlock in Research/ });
    expect(links).toHaveLength(2);
    expect(links[0].getAttribute("href")).toBe("/research");
    expect(option("LOUNGES", "+2 Premium+").disabled).toBe(false);
    expect(option("LOUNGES", "−2 Budget+").disabled).toBe(true);
    expect(within(service("LOUNGES")).getAllByRole("link", { name: /Unlock in Research/ })).toHaveLength(1);
  });

  it("shows the pending setting with its date and starts the choice there", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services({ LOUNGES: { nextSetting: 1, effectiveFrom: "2066-12-13", changeableAt: "2066-12-13T00:00:00Z" } }));
    renderPage();
    await screen.findByTestId("service-LOUNGES-pending");
    expect(screen.getByTestId("service-LOUNGES-pending").textContent).toBe("From 13/12/2066: +1 Premium.");
    expect(option("LOUNGES", "+1 Premium").checked).toBe(true);
    expect(screen.getByTestId("service-LOUNGES-today").textContent).toBe("Today: 0 Standard");
  });

  it("disables the control during the cooldown and shows when it ends in game time", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services({ LOUNGES: { changeableAt: "2066-12-13T00:00:00Z" }, DESKS: { changeableAt: "2066-12-12T09:00:00Z" } }));
    renderPage();
    await waitFor(() => expect(option("LOUNGES", "+1 Premium").closest("fieldset")!.disabled).toBe(true));
    expect(within(service("LOUNGES")).getByRole("status").textContent).toMatch(/^Next change possible at .*13\/12\/2066 \(game time\)\.$/);
    // A cooldown already over in game time does not lock.
    expect(option("DESKS", "+1 Premium").closest("fieldset")!.disabled).toBe(false);
  });
});

describe("ServicesPage: changing a service", () => {
  it("applies a setting, writes the answer and invalidates services, characteristics and Home", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services());
    const answer = services({ LOUNGES: { nextSetting: 1, effectiveFrom: "2066-12-13", changeableAt: "2066-12-13T00:00:00Z" } });
    const put = vi.spyOn(api, "changeService").mockResolvedValue(answer);
    const { client } = renderPage();
    const invalidate = vi.spyOn(client, "invalidateQueries");
    await screen.findByTestId("service-LOUNGES");
    expect(applyButton("LOUNGES").disabled).toBe(true); // nothing chosen yet
    fireEvent.click(option("LOUNGES", "+1 Premium"));
    expect(applyButton("LOUNGES").disabled).toBe(false);
    fireEvent.click(applyButton("LOUNGES"));
    await screen.findByText("Lounges changed. The new setting applies from the next game day.");
    expect(put).toHaveBeenCalledWith("LOUNGES", 1);
    expect(client.getQueryData(servicesKeys.overview())).toEqual(answer);
    const keys = invalidate.mock.calls.map(([f]) => JSON.stringify(f?.queryKey));
    expect(keys).toContain(JSON.stringify(operationsKeys.characteristics()));
    expect(keys).toContain(JSON.stringify(homeKeys.all));
    expect(screen.getByTestId("service-LOUNGES-pending").textContent).toBe("From 13/12/2066: +1 Premium.");
  });

  const errors = [
    { code: "operations.unknown_service", status: 404, text: "This service does not exist any more. The page has been refreshed." },
    { code: "operations.invalid_setting", status: 400, text: "Pick one of the five settings, from −2 to +2." },
    { code: "operations.setting_locked", status: 409, text: "This setting is locked. Finish its research first." }
  ];
  for (const e of errors) {
    it(`maps ${e.code} to words`, async () => {
      vi.spyOn(api, "getServices").mockResolvedValue(services());
      vi.spyOn(api, "changeService").mockRejectedValue(new ApiError(e.status, e.code, "server words"));
      renderPage();
      await screen.findByTestId("service-LOUNGES");
      fireEvent.click(option("LOUNGES", "+1 Premium"));
      fireEvent.click(applyButton("LOUNGES"));
      expect((await within(service("LOUNGES")).findByRole("alert")).textContent).toBe(e.text);
    });
  }

  it("maps operations.service_change_cooldown, shows its changeableAt and locks the control", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(services());
    vi.spyOn(api, "changeService").mockRejectedValue(new ApiError(409, "operations.service_change_cooldown", "x", { changeableAt: "2066-12-13T00:00:00Z" }));
    renderPage();
    await screen.findByTestId("service-LOUNGES");
    fireEvent.click(option("LOUNGES", "+1 Premium"));
    fireEvent.click(applyButton("LOUNGES"));
    expect((await within(service("LOUNGES")).findByRole("alert")).textContent).toBe("This service was changed recently. Wait until the next change is possible.");
    expect(within(service("LOUNGES")).getByRole("status").textContent).toContain("13/12/2066 (game time)");
    expect(option("LOUNGES", "+1 Premium").closest("fieldset")!.disabled).toBe(true);
  });

  it("shows a load error with Try again", async () => {
    vi.spyOn(api, "getServices").mockRejectedValueOnce(new ApiError(503, "http.503", "Service unavailable")).mockResolvedValue(services());
    renderPage();
    expect((await screen.findByRole("alert")).textContent).toBe("Service unavailable");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    await screen.findByTestId("service-LOUNGES");
  });

  it("still works without the catalogue (no preview)", async () => {
    vi.spyOn(api, "getServiceCatalogue").mockRejectedValue(new ApiError(503, "http.503", "x"));
    vi.spyOn(api, "getServices").mockResolvedValue(services());
    renderPage();
    await screen.findByText(/The effect of each setting cannot be shown right now/);
    expect(option("LOUNGES", "+1 Premium").getAttribute("aria-describedby")).toBeNull();
  });

  it("shows today's totals", async () => {
    vi.spyOn(api, "getServices").mockResolvedValue(
      services({ LOUNGES: { setting: 1 } }, { points: { VALUE_FOR_MONEY: -7, COMFORT: 14, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 0 }, costPerPassenger: 2 })
    );
    renderPage();
    const totals = await screen.findByTestId("services-totals");
    expect(within(totals).getByRole("row", { name: "Value for money −7" })).toBeTruthy();
    expect(within(totals).getByRole("row", { name: "Comfort +14" })).toBeTruthy();
    expect(screen.getByTestId("services-cost").textContent).toBe("Cost per passenger: +2 cash per passenger");
  });
});
