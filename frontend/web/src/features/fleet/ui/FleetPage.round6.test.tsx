import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as networkApi from "../../network/api/networkApi";
import * as fleetApi from "../api/fleetApi";
import { activeRoute, aircraft, model } from "../testing/fixtures";
import { DeliveryCountdown } from "./DeliveryCountdown";
import { FleetPage } from "./FleetPage";

/**
 * Real timers: reads every 20 ms. The timeout is long so a loaded machine never gives up before the
 * second read; the "still arriving" test passes a short one on purpose.
 */
function renderPage(timeoutMs = 10_000) {
  renderWithClient(
    <MemoryRouter>
      <FleetPage pollOptions={{ intervalMs: 20, timeoutMs }} />
    </MemoryRouter>
  );
}

/** Generous: polling tests run alongside many others, and a loaded CI machine is slow. */
const SLOW = { timeout: 10_000 };

const button = (scope: HTMLElement, name: string | RegExp) => within(scope).getByRole("button", { name }) as HTMLButtonElement;
const reasonOf = (el: HTMLElement) => document.getElementById(el.getAttribute("aria-describedby")!)!.textContent;

beforeEach(() => {
  vi.spyOn(networkApi, "listRoutes").mockResolvedValue([activeRoute()]);
  vi.spyOn(fleetApi, "listModels").mockResolvedValue([model()]);
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("FleetPage: delivery", { timeout: 20_000 }, () => {
  it("shows an aircraft on its way with every action disabled and why, then in service once delivered", async () => {
    const onItsWay = aircraft({ status: "IN_DELIVERY", deliveredAt: null, deliveryDueAt: new Date(Date.now() - 1_000).toISOString() });
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([onItsWay]);
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValueOnce(onItsWay).mockResolvedValue(aircraft());
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    expect(within(card).getByText("In delivery")).toBeTruthy();
    expect(within(card).getByText("Arriving now…")).toBeTruthy();
    for (const name of ["Assign", "Reconfigure cabin", /Check A/, /Check D/, "Sell"]) {
      const action = button(card, name);
      expect(action.disabled).toBe(true);
      expect(reasonOf(action)).toBe("On its way to your hub: actions unlock once it is delivered.");
    }

    await waitFor(() => expect(within(card).getByText("In service")).toBeTruthy(), SLOW);
    expect(getAircraft).toHaveBeenCalledTimes(2);
    expect(button(card, "Sell").disabled).toBe(false);
  });

  it("says 'still arriving' with Check again when the delivery takes too long", async () => {
    const late = aircraft({ status: "IN_DELIVERY", deliveredAt: null, deliveryDueAt: null });
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([late]);
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(late);
    renderPage(200);
    expect(await screen.findByText(/Still arriving/, undefined, SLOW)).toBeTruthy();
    expect(screen.getByRole("button", { name: "Check again" })).toBeTruthy();
  });
});

describe("DeliveryCountdown (fake timers)", () => {
  it("ticks every second from the local clock", () => {
    vi.useFakeTimers();
    const t0 = Date.parse("2026-12-12T10:00:00Z");
    vi.setSystemTime(t0);
    renderWithClient(<DeliveryCountdown aircraft={{ deliveryDueAt: new Date(t0 + 62_000).toISOString() }} />);
    expect(screen.getByText("Arrives in 1:02")).toBeTruthy();
    expect(screen.getByLabelText("Arrives in 1 minute 2 seconds")).toBeTruthy();
    act(() => void vi.advanceTimersByTime(3_000));
    expect(screen.getByText("Arrives in 0:59")).toBeTruthy();
    act(() => void vi.advanceTimersByTime(59_000));
    expect(screen.getByText("Arriving now…")).toBeTruthy();
  });

  it("without a due time just says the aircraft is on its way", () => {
    renderWithClient(<DeliveryCountdown aircraft={{ deliveryDueAt: undefined }} />);
    expect(screen.getByText("On its way to your hub…")).toBeTruthy();
  });
});

describe("FleetPage: selling", { timeout: 20_000 }, () => {
  it("shows the quote, sells for that value, re-quotes when the value changed, and drops the aircraft", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft({ ageBand: 2, wearPercent: 30 })]);
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(aircraft({ ageBand: 2, wearPercent: 31 }));
    const quote = vi
      .spyOn(fleetApi, "getSaleQuote")
      .mockResolvedValueOnce({ value: 23_800_000, partsValue: 4_000_000, ageBand: 2, wear: 30 })
      .mockResolvedValue({ value: 23_700_000, partsValue: 4_000_000, ageBand: 2, wear: 31 });
    const sell = vi
      .spyOn(fleetApi, "sellAircraft")
      .mockRejectedValueOnce(new ApiError(409, "fleet.sale_value_changed", "x"))
      .mockResolvedValue({ aircraftId: "a-1", value: 23_700_000, requestId: "req-1" });
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    fireEvent.click(button(card, "Sell"));
    const dialog = screen.getByRole("dialog", { name: "Sell AM-7Q3K" });
    const confirm = await within(dialog).findByRole("button", { name: "Sell for 23,800,000 cash" });
    expect(within(dialog).getByText("4,000,000 cash")).toBeTruthy();
    expect(within(dialog).getByText("Young (band 2 of 5)")).toBeTruthy();
    expect(within(dialog).getByText("30%")).toBeTruthy();

    fireEvent.click(confirm);
    expect((await within(dialog).findByRole("alert")).textContent).toBe(
      "The sale value changed from 23,800,000 to 23,700,000 cash. Confirm again to sell for the new value."
    );
    expect(sell).toHaveBeenLastCalledWith("a-1", 23_800_000);
    expect(quote).toHaveBeenCalledTimes(2);

    fireEvent.click(await within(dialog).findByRole("button", { name: "Sell for 23,700,000 cash" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(sell).toHaveBeenLastCalledWith("a-1", 23_700_000);
    expect(screen.queryByTestId("aircraft-a-1")).toBeNull();
    expect(screen.getByText(/Sold AM-7Q3K for 23,700,000 cash/)).toBeTruthy();
  });

  it("blocks selling an assigned aircraft with a reason", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft({ assignment: { routeId: "r-1", weeklyRotations: 3 } })]);
    renderPage();
    const sell = button(await screen.findByTestId("aircraft-a-1"), "Sell");
    expect(sell.disabled).toBe(true);
    expect(reasonOf(sell)).toContain("Unassign the aircraft before selling it.");
  });

  it("shows other rejections in the dialog", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(aircraft());
    vi.spyOn(fleetApi, "getSaleQuote").mockResolvedValue({ value: 1_000, partsValue: 100, ageBand: 1, wear: 0 });
    vi.spyOn(fleetApi, "sellAircraft").mockRejectedValue(new ApiError(409, "fleet.aircraft_assigned", "x"));
    renderPage();
    fireEvent.click(button(await screen.findByTestId("aircraft-a-1"), "Sell"));
    fireEvent.click(await screen.findByRole("button", { name: "Sell for 1,000 cash" }));
    expect((await screen.findByRole("alert")).textContent).toBe("The aircraft flies a route. Unassign it before selling it.");
  });
});

describe("FleetPage: weekly calendar", { timeout: 20_000 }, () => {
  const assigned = aircraft({ assignment: { routeId: "r-1", weeklyRotations: 1 }, utilisation: 0.0595 });

  it("opens the calendar from the server's departures, saves through the schedule mutation and updates the card", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([assigned]);
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue({ ...assigned, departures: [0], roundTripMinutes: 600 });
    const saved = { ...assigned, assignment: { routeId: "r-1", weeklyRotations: 16 }, departures: Array.from({ length: 16 }, (_, i) => i * 600), roundTripMinutes: 600, utilisation: 0.952 };
    const put = vi.spyOn(fleetApi, "setSchedule").mockResolvedValue(saved);
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    expect(within(card).getByRole("meter", { name: "Utilisation" }).getAttribute("aria-valuenow")).toBe("5");
    fireEvent.click(button(card, "Schedule"));
    const dialog = screen.getByRole("dialog", { name: "Schedule of AM-7Q3K" });
    await within(dialog).findByRole("button", { name: "Remove departure Monday 00:00 to Monday 10:00" });
    expect(within(dialog).getByText(/One round trip on DXB → LHR takes/)).toBeTruthy();

    fireEvent.click(within(dialog).getByRole("button", { name: "Fill the week" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Save schedule" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(put).toHaveBeenCalledWith("a-1", { routeId: "r-1", departures: saved.departures });
    expect(within(card).getByText("Schedule saved: 16 departures a week.")).toBeTruthy();
    expect(within(card).getByText("DXB → LHR · 16 rotations a week")).toBeTruthy();
    expect(within(card).getByRole("meter", { name: "Utilisation" }).getAttribute("aria-valuenow")).toBe("95");
  });

  it("maps fleet.schedule_overlap from the server to a message in the calendar", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([assigned]);
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue({ ...assigned, departures: [0], roundTripMinutes: 600 });
    vi.spyOn(fleetApi, "setSchedule").mockRejectedValue(new ApiError(409, "fleet.schedule_overlap", "x"));
    renderPage();

    fireEvent.click(button(await screen.findByTestId("aircraft-a-1"), "Schedule"));
    const dialog = screen.getByRole("dialog");
    fireEvent.click(await within(dialog).findByRole("button", { name: "Add departure Tuesday 00:00" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Save schedule" }));
    expect((await within(dialog).findByRole("alert")).textContent).toBe("Two round trips in this week overlap. Move or remove one of them.");
  });

  it("starts from back-to-back rotations when the server sends no departures, and explains when there is no round trip", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([{ ...assigned, assignment: { routeId: "r-1", weeklyRotations: 2 } }]);
    const getAircraft = vi.spyOn(fleetApi, "getAircraft").mockResolvedValue({ ...assigned, assignment: { routeId: "r-1", weeklyRotations: 2 }, roundTripMinutes: 600 });
    renderPage();

    fireEvent.click(button(await screen.findByTestId("aircraft-a-1"), "Schedule"));
    await screen.findByRole("button", { name: "Remove departure Monday 10:00 to Monday 20:00" });
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    getAircraft.mockResolvedValue({ ...assigned, roundTripMinutes: undefined });
    fireEvent.click(button(screen.getByTestId("aircraft-a-1"), "Schedule"));
    expect(await screen.findByText(/The weekly calendar is not available for this aircraft yet/)).toBeTruthy();
  });

  it("offers no calendar for an unassigned aircraft", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    renderPage();
    const card = await screen.findByTestId("aircraft-a-1");
    expect(within(card).queryByRole("button", { name: "Schedule" })).toBeNull();
  });
});
