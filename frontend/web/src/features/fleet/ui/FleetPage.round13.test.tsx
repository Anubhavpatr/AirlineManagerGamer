import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as networkApi from "../../network/api/networkApi";
import * as researchApi from "../../research/api/researchApi";
import { item, overview } from "../../research/testing/fixtures";
import * as fleetApi from "../api/fleetApi";
import { AircraftModelSchema, AircraftSchema } from "../api/fleetApi";
import { cargoText, isFreighter } from "../model/freighter";
import { activeRoute, aircraft, model } from "../testing/fixtures";
import { FleetPage } from "./FleetPage";

/** Round 13 (brief U-c): freighters in the catalogue, the buy and order form and the fleet list. */
const freighter = model({ modelId: "KF-20", name: "Kestrel 20F", rangeKm: 2_200, cabinUnits: 0, maxBusiness: 0, maxFirst: 0, price: 1_500_000, cargoTonnes: 20, unlockResearchId: "CRG-KF-20" });

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <FleetPage pollOptions={{ intervalMs: 20, timeoutMs: 10_000 }} quoteDebounceMs={0} />
    </MemoryRouter>
  );
}
async function openBuy() {
  fireEvent.click(await screen.findByRole("button", { name: "Buy Kestrel 20F" }));
  return screen.getByRole("dialog", { name: "Buy Kestrel 20F" });
}

beforeEach(() => {
  vi.spyOn(networkApi, "listRoutes").mockResolvedValue([activeRoute()]);
  vi.spyOn(researchApi, "getResearchOverview").mockResolvedValue(overview({ items: [item({ researchId: "CRG-KF-20", track: "CARGO", name: "Kestrel 20F freighter" })] }));
  vi.spyOn(fleetApi, "listModels").mockResolvedValue([freighter, model({ cargoTonnes: 0 })]);
  vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("freighters", () => {
  it("cargoTonnes is additive: absent and 0 are passenger aircraft", () => {
    expect(AircraftModelSchema.parse(model()).cargoTonnes).toBeUndefined();
    expect(AircraftSchema.parse(aircraft({ cargoTonnes: 60 })).cargoTonnes).toBe(60);
    expect(AircraftSchema.safeParse(aircraft({ cargoTonnes: -1 })).success).toBe(false);
    expect([{}, { cargoTonnes: 0 }, { cargoTonnes: 20 }].map(isFreighter)).toEqual([false, false, true]);
    expect(cargoText({ cargoTonnes: 120 })).toBe("120 tonnes");
  });

  it("shows the tonnes in the catalogue and no cabin; a passenger model keeps its cabin", async () => {
    renderPage();
    const card = await screen.findByTestId("model-KF-20");
    expect(within(card).getByText("Cargo").nextElementSibling?.textContent).toBe("20 tonnes · no passengers");
    expect(card.textContent).toContain("Short-haul freighter");
    expect(within(card).queryByText("Cabin")).toBeNull();
    expect(within(screen.getByTestId("model-AM-220")).getByText("Cabin")).toBeTruthy();
  });

  it("a locked freighter names its cargo research", async () => {
    vi.spyOn(fleetApi, "listModels").mockResolvedValue([{ ...freighter, locked: true }]);
    renderPage();
    const card = await screen.findByTestId("model-KF-20");
    await waitFor(() => expect(card.textContent).toContain("finish the research Kestrel 20F freighter"));
    expect((within(card).getByRole("button", { name: "Buy Kestrel 20F" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("buys one without cabin inputs, sending zero seats, and lists its tonnes at once", async () => {
    const buy = vi.spyOn(fleetApi, "buyAircraft").mockResolvedValue({ aircraftId: "a-9", status: "PENDING_PAYMENT", price: 1_500_000 });
    vi.spyOn(fleetApi, "getAircraft").mockResolvedValue(aircraft({ aircraftId: "a-9", status: "PENDING_PAYMENT", economy: 0, business: 0, cargoTonnes: 20 }));
    renderPage();
    const dialog = await openBuy();
    expect(within(dialog).getByTestId("buy-cargo").textContent).toContain("carries 20 tonnes of cargo");
    expect(within(dialog).queryByRole("slider")).toBeNull();
    expect(within(dialog).getAllByRole("spinbutton")).toHaveLength(1); // the quantity only
    fireEvent.click(within(dialog).getByRole("button", { name: "Buy for 1,500,000 cash" }));
    await waitFor(() => expect(buy).toHaveBeenCalledWith({ modelId: "KF-20", economy: 0, business: 0, first: 0 }));
    expect((await screen.findByTestId("aircraft-a-9")).textContent).toContain("20 tonnes");
  });

  it("orders several through the unchanged quote and order flow, with zero seats", async () => {
    vi.spyOn(fleetApi, "getOrderQuote").mockResolvedValue({ modelId: "KF-20", quantity: 2, listPrice: 1_500_000, discountBp: 150, unitPrice: 1_477_500, total: 2_955_000, capBp: 600 });
    const order: fleetApi.AircraftOrder = { orderId: "o-1", modelId: "KF-20", quantity: 2, unitPrice: 1_477_500, discountBp: 150, total: 2_955_000, status: "PAYMENT_PENDING", created: 0, aircraftIds: [] };
    const place = vi.spyOn(fleetApi, "placeOrder").mockResolvedValue(order);
    vi.spyOn(fleetApi, "getOrder").mockResolvedValue(order);
    renderPage();
    const dialog = await openBuy();
    fireEvent.change(within(dialog).getByLabelText("Number of aircraft"), { target: { value: "2" } });
    fireEvent.click(await within(dialog).findByRole("button", { name: "Order 2 for 2,955,000 cash" }));
    await waitFor(() => expect(place).toHaveBeenCalledWith({ modelId: "KF-20", economy: 0, business: 0, first: 0, quantity: 2 }));
  });

  it("shows fleet.invalid_cabin although there is no cabin field", async () => {
    vi.spyOn(fleetApi, "buyAircraft").mockRejectedValue(new ApiError(400, "fleet.invalid_cabin", "raw"));
    renderPage();
    const dialog = await openBuy();
    fireEvent.click(within(dialog).getByRole("button", { name: "Buy for 1,500,000 cash" }));
    expect((await within(dialog).findByRole("alert")).textContent).toMatch(/do not fit the cabin/);
  });

  it("lists a freighter with its tonnes, every action but the cabin", async () => {
    vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([aircraft({ modelId: "KF-20", modelName: "Kestrel 20F", economy: 0, business: 0, cargoTonnes: 20 }), aircraft({ aircraftId: "a-2" })]);
    renderPage();
    const card = await screen.findByTestId("aircraft-a-1");
    expect(within(card).getByText("Cargo").nextElementSibling?.textContent).toBe("20 tonnes");
    expect(within(card).queryByText("Seats")).toBeNull();
    expect(within(card).queryByRole("button", { name: "Reconfigure cabin" })).toBeNull();
    for (const name of ["Assign", "Sell"]) expect(within(card).getByRole("button", { name })).toBeTruthy();
    expect(within(screen.getByTestId("aircraft-a-2")).getByRole("button", { name: "Reconfigure cabin" })).toBeTruthy();
  });
});
