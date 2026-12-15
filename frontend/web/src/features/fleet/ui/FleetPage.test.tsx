import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../../network/api/networkApi";
import * as fleetApi from "../api/fleetApi";
import { AircraftModel } from "../api/fleetApi";
import { activeRoute, aircraft, model } from "../testing/fixtures";
import { FleetPage } from "./FleetPage";
import { renderWithClient } from "../../../shared/testing/render";

const DXB_LHR = activeRoute();
const DXB_DOH = activeRoute({ routeId: "r-2", from: "DXB", to: "DOH", distanceKm: 380 });
const swift = model();
const hopper = model({ modelId: "AM-90", name: "Hopper 90", rangeKm: 2_000, cabinUnits: 90, maxBusiness: 10, maxFirst: 0, price: 9_000_000, checkACost: 50_000, checkDCost: 400_000 });

/** The catalogue as fleet-service answers it: fit facts only with a routeId. */
function mockCatalogue(fit: Record<string, Record<string, Pick<AircraftModel, "fits" | "maxWeeklyRotations">>> = {}) {
  return vi.spyOn(fleetApi, "listModels").mockImplementation(async (routeId) =>
    [swift, hopper].map((m) => (routeId ? { ...m, ...(fit[routeId]?.[m.modelId] ?? { fits: true, maxWeeklyRotations: 10 }) } : m))
  );
}

/**
 * Reads every 20 ms by default; a long timeout so a loaded machine never gives up early (the
 * "gives up" test passes a short one). A test that checks a pending state between two reads slows
 * the reads down, so a loaded machine cannot finish both before the check.
 */
function renderPage(timeoutMs = 10_000, intervalMs = 20) {
  renderWithClient(
    <MemoryRouter>
      <FleetPage pollOptions={{ intervalMs, timeoutMs }} />
    </MemoryRouter>
  );
}

beforeEach(() => {
  vi.spyOn(networkApi, "listRoutes").mockResolvedValue([DXB_LHR, DXB_DOH, activeRoute({ routeId: "r-x", status: "CLOSED", to: "JFK" })]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("FleetPage: catalogue", () => {
  it("lists models with price, range and runway needs in plain words, and only ACTIVE routes in the picker", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    mockCatalogue();
    renderPage();

    const card = await screen.findByTestId("model-AM-220");
    expect(card.textContent).toContain("40,000,000 cash");
    expect(card.textContent).toContain("6,000 km");
    expect(card.textContent).toContain("Medium-haul");
    expect(card.textContent).toContain("Needs runway category 5 or higher at both airports");
    expect(within(screen.getByTestId("model-AM-90")).getByText(/Short-haul/)).toBeTruthy();

    const picker = screen.getByLabelText("Check against route") as HTMLSelectElement;
    await waitFor(() => expect(picker.disabled).toBe(false));
    expect(Array.from(picker.options).map((o) => o.textContent)).toEqual(["No route: show every model", "DXB → DOH · 380 km", "DXB → LHR · 5,492 km"]);
    expect((screen.getByLabelText("Only models that fit this route") as HTMLInputElement).disabled).toBe(true);
    expect(screen.getByText("No aircraft yet. Pick a model from the catalogue to buy your first one.")).toBeTruthy();
  });

  it("loads the catalogue for a chosen route, shows fit and weekly rotations, and filters to fitting models", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    const listModels = mockCatalogue({ "r-1": { "AM-220": { fits: true, maxWeeklyRotations: 6 }, "AM-90": { fits: false, maxWeeklyRotations: 0 } } });
    renderPage();
    await screen.findByTestId("model-AM-220");

    fireEvent.change(screen.getByLabelText("Check against route"), { target: { value: "r-1" } });
    await waitFor(() => expect(listModels).toHaveBeenLastCalledWith("r-1"));
    const swiftCard = await screen.findByTestId("model-AM-220");
    await within(swiftCard).findByText("Fits this route");
    expect(within(swiftCard).getByText("Up to 6 round trips a week on DXB → LHR.")).toBeTruthy();
    const hopperCard = screen.getByTestId("model-AM-90");
    expect(within(hopperCard).getByText("Does not fit")).toBeTruthy();
    expect(within(hopperCard).getByText("Range too short for this route (5,492 km).")).toBeTruthy();

    fireEvent.click(screen.getByLabelText("Only models that fit this route"));
    expect(screen.queryByTestId("model-AM-90")).toBeNull();
    expect(screen.getByTestId("model-AM-220")).toBeTruthy();
  });
});

describe("FleetPage: buying", () => {
  it("buys with the chosen seats, then shows the aircraft pending until the payment settles", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    mockCatalogue();
    const buy = vi.spyOn(fleetApi, "buyAircraft").mockResolvedValue({ aircraftId: "a-9", status: "PENDING_PAYMENT", price: 9_000_000 });
    const delivered = aircraft({ aircraftId: "a-9", modelId: "AM-90", modelName: "Hopper 90", registration: "AM-9ZZZ", economy: 70, business: 10, first: 0, wearPercent: 0 });
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValueOnce({ ...delivered, status: "PENDING_PAYMENT" }).mockResolvedValue(delivered);
    renderPage(10_000, 250);

    fireEvent.click(await screen.findByRole("button", { name: "Buy Hopper 90" }));
    const dialog = screen.getByRole("dialog", { name: "Buy Hopper 90" });
    expect(document.activeElement).toBe(within(dialog).getByLabelText("Economy seats"));
    expect(within(dialog).getByText(/90 seats · 90 of 90 cabin units used/)).toBeTruthy();

    fireEvent.change(within(dialog).getByLabelText("Economy seats"), { target: { value: "70" } });
    fireEvent.change(within(dialog).getByLabelText("Business seats"), { target: { value: "10" } });
    expect(within(dialog).getByText("0 left")).toBeTruthy();
    fireEvent.click(within(dialog).getByRole("button", { name: "Buy for 9,000,000 cash" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(buy).toHaveBeenCalledWith({ modelId: "AM-90", economy: 70, business: 10, first: 0 });
    expect(screen.getByText(/Order placed: Hopper 90 for 9,000,000 cash/)).toBeTruthy();
    const card = screen.getByTestId("aircraft-a-9");
    expect(within(card).getByText("Awaiting payment")).toBeTruthy();
    expect(within(card).getByText(/Waiting for the payment/)).toBeTruthy();

    await waitFor(() => expect(within(screen.getByTestId("aircraft-a-9")).getByText("In service")).toBeTruthy(), { timeout: 10_000 });
    expect(within(screen.getByTestId("aircraft-a-9")).getByText(/AM-9ZZZ/)).toBeTruthy();
  });

  it("disables Buy for an empty cabin, and shows the server's fleet.invalid_cabin under the sliders", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    mockCatalogue();
    vi.spyOn(fleetApi, "buyAircraft").mockRejectedValue(new ApiError(400, "fleet.invalid_cabin", "Cabin over capacity"));
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Buy Hopper 90" }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText("Economy seats"), { target: { value: "0" } });
    expect((within(dialog).getByRole("button", { name: /^Buy for/ }) as HTMLButtonElement).disabled).toBe(true);
    expect(within(dialog).getByRole("alert").textContent).toBe("Add at least one seat.");

    fireEvent.change(within(dialog).getByLabelText("Economy seats"), { target: { value: "50" } });
    fireEvent.click(within(dialog).getByRole("button", { name: /^Buy for/ }));
    expect((await within(dialog).findByRole("alert")).textContent).toBe(
      "These seats do not fit the cabin. Check the seat limits and the cabin space left."
    );
  });

  it("shows other buy errors for the whole form, and closes on Escape", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
    mockCatalogue();
    vi.spyOn(fleetApi, "buyAircraft").mockRejectedValue(new ApiError(404, "fleet.model_not_found", "nope"));
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Buy Swift 220" }));
    fireEvent.click(screen.getByRole("button", { name: /^Buy for/ }));
    expect((await screen.findByRole("alert")).textContent).toBe("This aircraft model is no longer in the catalogue. Pick another one.");
    fireEvent.keyDown(screen.getByRole("dialog"), { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("shows a cancelled order with its reason", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft({ status: "CANCELLED", cancelReason: "wallet.insufficient_funds", deliveredAt: null })]);
    mockCatalogue();
    renderPage();
    const card = await screen.findByTestId("aircraft-a-1");
    expect(within(card).getByText("Cancelled")).toBeTruthy();
    expect(within(card).getByText("Not enough cash to pay for the aircraft.")).toBeTruthy();
    expect(within(card).queryByRole("button")).toBeNull();
  });
});

describe("FleetPage: fleet list and actions", () => {
  it("shows seats, a wear bar with text, the age band and the assignment", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([
      aircraft({ wearPercent: 83.4, ageBand: 3, assignment: { routeId: "r-1", weeklyRotations: 4 } }),
      aircraft({ aircraftId: "a-2", registration: "AM-2BBB", orderedAt: "2026-12-01T00:00:00Z" })
    ]);
    mockCatalogue();
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    expect(within(card).getByText("150 Economy · 12 Business · 0 First")).toBeTruthy();
    const meter = within(card).getByRole("meter", { name: "Wear" });
    expect(meter.getAttribute("aria-valuenow")).toBe("83");
    expect(within(card).getByText("83% · Too worn to fly")).toBeTruthy();
    expect(within(card).getByText("Mid-life (band 3 of 5)")).toBeTruthy();
    expect(await within(card).findByText("DXB → LHR · 4 rotations a week")).toBeTruthy();
    expect(within(screen.getByTestId("aircraft-a-2")).getByText("Unassigned")).toBeTruthy();
    expect(within(screen.getByTestId("aircraft-a-2")).getByText("13% · Good condition")).toBeTruthy();
  });

  it("shows check costs, explains disabled actions, and polls a pending check", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft({ assignment: { routeId: "r-1", weeklyRotations: 4 } })]);
    mockCatalogue();
    const check = vi.spyOn(fleetApi, "requestCheck").mockResolvedValue({ aircraftId: "a-1", check: "A", cost: 150_000 });
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValueOnce(aircraft({ pendingCheck: "A" })).mockResolvedValue(aircraft({ wearPercent: 0 }));
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    const checkA = await within(card).findByRole("button", { name: "Check A · 150,000 cash" });
    expect(within(card).getByRole("button", { name: "Check D · 1,200,000 cash" })).toBeTruthy();
    const reconfigure = within(card).getByRole("button", { name: "Reconfigure cabin" }) as HTMLButtonElement;
    expect(reconfigure.disabled).toBe(true);
    expect(document.getElementById(reconfigure.getAttribute("aria-describedby")!)!.textContent).toContain("Unassign the aircraft to change its cabin.");

    fireEvent.click(checkA);
    await within(card).findByText("Check A ordered for 150,000 cash.");
    expect(check).toHaveBeenCalledWith("a-1", "A");
    expect(within(card).getByText(/Check A requested, waiting for the payment/)).toBeTruthy();
    expect((within(card).getByRole("button", { name: /Check D/ }) as HTMLButtonElement).disabled).toBe(true);
    expect(within(card).getByText(/Check A is waiting for payment\./)).toBeTruthy();

    await waitFor(() => expect(within(card).getByText("0% · Good condition")).toBeTruthy());
    expect((within(card).getByRole("button", { name: /Check D/ }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("maps a check rejection to its message", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    mockCatalogue();
    vi.spyOn(fleetApi, "requestCheck").mockRejectedValue(new ApiError(409, "fleet.check_not_needed", "x"));
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(aircraft());
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: /Check A/ }));
    expect((await screen.findByRole("alert")).textContent).toBe("The aircraft is barely worn, so no check is needed yet.");
  });

  it("gives up polling a pending order after the timeout with 'still processing'", async () => {
    const pending = aircraft({ status: "PENDING_PAYMENT", registration: "", deliveredAt: null });
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([pending]);
    mockCatalogue();
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(pending);
    renderPage(200);

    // 5 s, not 2 s: the 200 ms poll timeout is reached in about 0.6 s alone, but the full suite runs
    // files in parallel and can stretch it past 2 s (decision 17 of docs/decisions/agent-trainingui.md).
    expect(await screen.findByText(/Still processing/, undefined, { timeout: 5000 })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Check again" })).toBeTruthy();
  }, 10_000);

  it("reconfigures the cabin of an unassigned aircraft", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    mockCatalogue();
    const save = vi.spyOn(fleetApi, "reconfigureCabin").mockResolvedValue(aircraft({ economy: 120, business: 30, first: 0 }));
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    await waitFor(() => expect((within(card).getByRole("button", { name: "Reconfigure cabin" }) as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(within(card).getByRole("button", { name: "Reconfigure cabin" }));
    const dialog = screen.getByRole("dialog", { name: "Cabin of AM-7Q3K" });
    expect((within(dialog).getByRole("button", { name: "Save cabin" }) as HTMLButtonElement).disabled).toBe(true); // unchanged
    fireEvent.change(within(dialog).getByLabelText("Economy seats"), { target: { value: "120" } });
    fireEvent.change(within(dialog).getByLabelText("Business seats"), { target: { value: "30" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save cabin" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(save).toHaveBeenCalledWith("a-1", { economy: 120, business: 30, first: 0 });
    expect(within(card).getByText("120 Economy · 30 Business · 0 First")).toBeTruthy();
  });

  it("unassigns an aircraft", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft({ assignment: { routeId: "r-1", weeklyRotations: 4 } })]);
    mockCatalogue();
    const unassign = vi.spyOn(fleetApi, "unassignAircraft").mockResolvedValue(undefined);
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Unassign" }));
    await waitFor(() => expect(within(screen.getByTestId("aircraft-a-1")).getByText("Unassigned")).toBeTruthy());
    expect(unassign).toHaveBeenCalledWith("a-1");
  });
});

describe("FleetPage: assign dialog", () => {
  it("caps the weekly rotations stepper at the model's limit for the chosen route", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    const listModels = mockCatalogue({ "r-2": { "AM-220": { fits: true, maxWeeklyRotations: 3 } }, "r-1": { "AM-220": { fits: true, maxWeeklyRotations: 2 } } });
    const assign = vi.spyOn(fleetApi, "assignAircraft").mockResolvedValue(aircraft({ assignment: { routeId: "r-1", weeklyRotations: 2 } }));
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    await waitFor(() => expect((within(card).getByRole("button", { name: "Assign" }) as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(within(card).getByRole("button", { name: "Assign" }));
    const dialog = screen.getByRole("dialog", { name: "Assign AM-7Q3K" });
    expect((within(dialog).getByLabelText("Route") as HTMLSelectElement).value).toBe("r-2"); // first by name: DXB → DOH
    await within(dialog).findByText("Round trips a week, 1 to 3 on this route.");
    expect(listModels).toHaveBeenCalledWith("r-2");

    const more = within(dialog).getByRole("button", { name: "One rotation more" }) as HTMLButtonElement;
    const count = within(dialog).getByLabelText("Weekly rotations") as HTMLInputElement;
    fireEvent.click(more);
    fireEvent.click(more);
    expect(count.value).toBe("3");
    expect(more.disabled).toBe(true);
    fireEvent.change(count, { target: { value: "50" } });
    expect(count.value).toBe("3");

    fireEvent.change(within(dialog).getByLabelText("Route"), { target: { value: "r-1" } });
    await within(dialog).findByText("Round trips a week, 1 to 2 on this route.");
    expect(count.value).toBe("2");
    fireEvent.click(within(dialog).getByRole("button", { name: "Assign" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(assign).toHaveBeenCalledWith("a-1", { routeId: "r-1", weeklyRotations: 2 });
    expect(await within(card).findByText("DXB → LHR · 2 rotations a week")).toBeTruthy();
    expect(within(card).getByRole("button", { name: "Reassign" })).toBeTruthy();
  });

  it("blocks a route the model cannot fly, and shows a server rejection in the dialog", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    mockCatalogue({ "r-2": { "AM-220": { fits: false, maxWeeklyRotations: 0 } }, "r-1": { "AM-220": { fits: true, maxWeeklyRotations: 5 } } });
    vi.spyOn(fleetApi, "assignAircraft").mockRejectedValue(new ApiError(409, "fleet.route_not_active", "x"));
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(aircraft());
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    await waitFor(() => expect((within(card).getByRole("button", { name: "Assign" }) as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(within(card).getByRole("button", { name: "Assign" }));
    const dialog = screen.getByRole("dialog");
    await within(dialog).findByText(/Swift 220 cannot fly DXB → DOH/);
    expect((within(dialog).getByRole("button", { name: "Assign" }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.change(within(dialog).getByLabelText("Route"), { target: { value: "r-1" } });
    await within(dialog).findByText("Round trips a week, 1 to 5 on this route.");
    fireEvent.click(within(dialog).getByRole("button", { name: "Assign" }));
    expect((await within(dialog).findByRole("alert")).textContent).toBe("This route is not active any more. Pick another route.");
  });

  it("disables Assign with a reason when the player has no active route", async () => {
    vi.mocked(networkApi.listRoutes).mockResolvedValue([]);
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft()]);
    mockCatalogue();
    renderPage();

    const card = await screen.findByTestId("aircraft-a-1");
    await within(card).findByText(/Open a route on the Network page first./);
    expect((within(card).getByRole("button", { name: "Assign" }) as HTMLButtonElement).disabled).toBe(true);
  });
});
