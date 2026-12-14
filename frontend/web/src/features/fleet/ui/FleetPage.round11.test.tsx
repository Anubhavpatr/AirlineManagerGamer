import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as networkApi from "../../network/api/networkApi";
import * as fleetApi from "../api/fleetApi";
import { AircraftOrder, OrderQuote } from "../api/fleetApi";
import { fleetKeys } from "../model/queryKeys";
import { activeRoute, model } from "../testing/fixtures";
import { FleetPage } from "./FleetPage";

/** Round 11 (brief Part 3): the quantity control, the quote and the order flow with polling. */
const hopper = model({ modelId: "AM-90", name: "Hopper 90", rangeKm: 2_000, cabinUnits: 90, maxBusiness: 10, maxFirst: 0, price: 9_000_000 });

const quote = (quantity: number, overrides: Partial<OrderQuote> = {}): OrderQuote => {
  const discountBp = Math.min(600, 150 * (quantity - 1));
  const unitPrice = 9_000_000 - Math.floor((9_000_000 * discountBp) / 10_000);
  return { modelId: "AM-90", quantity, listPrice: 9_000_000, discountBp, unitPrice, total: quantity * unitPrice, capBp: 600, ...overrides };
};
const order = (overrides: Partial<AircraftOrder> = {}): AircraftOrder => ({
  orderId: "o-1",
  modelId: "AM-90",
  quantity: 3,
  unitPrice: 8_730_000,
  discountBp: 300,
  total: 26_190_000,
  status: "PAYMENT_PENDING",
  created: 0,
  aircraftIds: [],
  ...overrides
});

function renderPage(timeoutMs = 10_000, intervalMs = 20) {
  return renderWithClient(
    <MemoryRouter>
      <FleetPage pollOptions={{ intervalMs, timeoutMs }} quoteDebounceMs={0} />
    </MemoryRouter>
  );
}

async function openBuy() {
  fireEvent.click(await screen.findByRole("button", { name: "Buy Hopper 90" }));
  return screen.getByRole("dialog", { name: "Buy Hopper 90" });
}
const quantityInput = (dialog: HTMLElement) => within(dialog).getByLabelText("Number of aircraft") as HTMLInputElement;
const submit = (dialog: HTMLElement) => within(dialog).getByRole("button", { name: /^(Buy|Order)/ }) as HTMLButtonElement;

beforeEach(() => {
  vi.spyOn(networkApi, "listRoutes").mockResolvedValue([activeRoute()]);
  vi.spyOn(fleetApi, "listModels").mockResolvedValue([hopper]);
  vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("BuyForm: quantity and quote", () => {
  it("starts at 1 (no quote, the old endpoint) and keeps the quantity within 1..10", async () => {
    const getQuote = vi.spyOn(fleetApi, "getOrderQuote");
    const buy = vi.spyOn(fleetApi, "buyAircraft").mockResolvedValue({ aircraftId: "a-9", status: "PENDING_PAYMENT", price: 9_000_000 });
    const place = vi.spyOn(fleetApi, "placeOrder");
    renderPage();
    const dialog = await openBuy();
    const input = quantityInput(dialog);
    expect(input.value).toBe("1");
    expect(input.min).toBe("1");
    expect(input.max).toBe("10");
    expect(within(dialog).getByText(/Order 2 or more to get a discount/)).toBeTruthy();

    for (const bad of ["0", "11", "2.5", ""]) {
      fireEvent.change(input, { target: { value: bad } });
      expect(input.getAttribute("aria-invalid")).toBe("true");
      expect(submit(dialog).disabled).toBe(true);
    }
    expect(within(dialog).getByText("Enter how many aircraft.")).toBeTruthy();

    fireEvent.change(input, { target: { value: "1" } });
    expect(submit(dialog).textContent).toBe("Buy for 9,000,000 cash");
    fireEvent.click(submit(dialog));
    await waitFor(() => expect(buy).toHaveBeenCalled());
    expect(place).not.toHaveBeenCalled();
    expect(getQuote).not.toHaveBeenCalled();
  });

  it("shows the quote from 2 aircraft: discount with one decimal, unit price, total and cap", async () => {
    const getQuote = vi.spyOn(fleetApi, "getOrderQuote").mockImplementation(async (_m, n) => quote(n));
    renderPage();
    const dialog = await openBuy();
    fireEvent.change(quantityInput(dialog), { target: { value: "4" } });
    const box = await within(dialog).findByTestId("order-quote");
    expect(getQuote).toHaveBeenLastCalledWith("AM-90", 4);
    const value = (term: string) => within(box).getByText(term).nextElementSibling?.textContent;
    expect(value("Discount")).toBe("4.5 %");
    expect(value("Price per aircraft")).toBe("8,595,000 cash");
    expect(value("Total")).toBe("34,380,000 cash");
    expect(value("Your discount cap")).toBe("6.0 %");
    expect(submit(dialog).textContent).toBe("Order 4 for 34,380,000 cash");
  });

  it("maps a quote's fleet.model_locked and fleet.invalid_quantity", async () => {
    vi.spyOn(fleetApi, "getOrderQuote").mockRejectedValue(new ApiError(409, "fleet.model_locked", "x"));
    renderPage();
    const dialog = await openBuy();
    fireEvent.change(quantityInput(dialog), { target: { value: "3" } });
    expect((await within(dialog).findByRole("alert")).textContent).toBe("Locked: finish its research to order this model.");
    expect(submit(dialog).disabled).toBe(true);
  });

  it("maps a quote's fleet.invalid_quantity under the input", async () => {
    vi.spyOn(fleetApi, "getOrderQuote").mockRejectedValue(new ApiError(400, "fleet.invalid_quantity", "x"));
    renderPage();
    const dialog = await openBuy();
    fireEvent.change(quantityInput(dialog), { target: { value: "3" } });
    await within(dialog).findByText("Order between 1 and 10 aircraft at a time.");
    expect(quantityInput(dialog).getAttribute("aria-invalid")).toBe("true");
  });
});

describe("FleetPage: an order of several aircraft", () => {
  it("posts the order and polls through PAID until COMPLETED, showing progress, then refreshes the fleet and Home", async () => {
    vi.spyOn(fleetApi, "getOrderQuote").mockImplementation(async (_m, n) => quote(n));
    const place = vi.spyOn(fleetApi, "placeOrder").mockResolvedValue(order());
    const getOrder = vi
      .spyOn(fleetApi, "getOrder")
      .mockResolvedValueOnce(order({ status: "PAID", created: 1, aircraftIds: ["a-1"] }))
      .mockResolvedValueOnce(order({ status: "PAID", created: 2, aircraftIds: ["a-1", "a-2"] }))
      .mockResolvedValue(order({ status: "COMPLETED", created: 3, aircraftIds: ["a-1", "a-2", "a-3"] }));
    const { client } = renderPage(10_000, 150);
    const invalidate = vi.spyOn(client, "invalidateQueries");
    const dialog = await openBuy();
    fireEvent.change(quantityInput(dialog), { target: { value: "3" } });
    await within(dialog).findByTestId("order-quote");
    fireEvent.click(submit(dialog));

    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(place).toHaveBeenCalledWith({ modelId: "AM-90", economy: 90, business: 0, first: 0, quantity: 3 });
    const status = () => within(screen.getByTestId("order-status")).getByText(/^Order of 3 Hopper 90/).closest("[data-status]") as HTMLElement;
    expect(status().textContent).toContain("waiting for the payment");
    await waitFor(() => expect(status().dataset.status).toBe("PAID"));
    expect(status().textContent).toMatch(/paid, [12] of 3 aircraft created/);
    await waitFor(() => expect(status().dataset.status).toBe("COMPLETED"), { timeout: 10_000 });
    expect(status().textContent).toContain("complete, 3 of 3 aircraft created");
    const calls = getOrder.mock.calls.length;
    await new Promise((r) => setTimeout(r, 400));
    expect(getOrder.mock.calls.length).toBe(calls); // settled: no more reads
    const keys = invalidate.mock.calls.map(([f]) => JSON.stringify(f?.queryKey));
    expect(keys).toContain(JSON.stringify(fleetKeys.aircraft.list()));
    expect(keys).toContain(JSON.stringify(homeKeys.all));
    fireEvent.click(screen.getByRole("button", { name: "Dismiss" }));
    expect(screen.queryByTestId("order-status")).toBeNull();
  });

  for (const final of [
    { status: "REJECTED" as const, text: "rejected, not enough cash" },
    { status: "TIMED_OUT" as const, text: "not confirmed in time" }
  ]) {
    it(`stops polling at ${final.status} and says so`, async () => {
      vi.spyOn(fleetApi, "getOrderQuote").mockImplementation(async (_m, n) => quote(n));
      vi.spyOn(fleetApi, "placeOrder").mockResolvedValue(order());
      const getOrder = vi.spyOn(fleetApi, "getOrder").mockResolvedValue(order({ status: final.status }));
      renderPage();
      const dialog = await openBuy();
      fireEvent.change(quantityInput(dialog), { target: { value: "3" } });
      await within(dialog).findByTestId("order-quote");
      fireEvent.click(submit(dialog));
      const alert = await within(await screen.findByTestId("order-status")).findByRole("alert");
      expect(alert.textContent).toContain(final.text);
      const calls = getOrder.mock.calls.length;
      await new Promise((r) => setTimeout(r, 200));
      expect(getOrder.mock.calls.length).toBe(calls);
    });
  }

  it("shows Still processing when the poll gives up, and Check again polls again", async () => {
    vi.spyOn(fleetApi, "getOrderQuote").mockImplementation(async (_m, n) => quote(n));
    vi.spyOn(fleetApi, "placeOrder").mockResolvedValue(order());
    const getOrder = vi.spyOn(fleetApi, "getOrder").mockResolvedValue(order({ status: "PAID", created: 1 }));
    renderPage(150);
    const dialog = await openBuy();
    fireEvent.change(quantityInput(dialog), { target: { value: "3" } });
    await within(dialog).findByTestId("order-quote");
    fireEvent.click(submit(dialog));
    await screen.findByText(/Still processing\. The order of 3 Hopper 90/, undefined, { timeout: 5_000 });
    getOrder.mockResolvedValue(order({ status: "COMPLETED", created: 3, aircraftIds: ["a", "b", "c"] }));
    fireEvent.click(screen.getByRole("button", { name: "Check again" }));
    await screen.findByText(/complete, 3 of 3 aircraft created/, undefined, { timeout: 5_000 });
  });

  const postErrors = [
    { code: "fleet.invalid_quantity", status: 400, text: "Order between 1 and 10 aircraft at a time." },
    { code: "fleet.invalid_cabin", status: 400, text: "These seats do not fit the cabin. Check the seat limits and the cabin space left." },
    { code: "fleet.model_not_found", status: 404, text: "This aircraft model is no longer in the catalogue. Pick another one." },
    { code: "fleet.model_locked", status: 409, text: "Locked: finish its research to order this model." }
  ];
  for (const e of postErrors) {
    it(`maps the order's ${e.code} to words and keeps the dialog open`, async () => {
      vi.spyOn(fleetApi, "getOrderQuote").mockImplementation(async (_m, n) => quote(n));
      vi.spyOn(fleetApi, "placeOrder").mockRejectedValue(new ApiError(e.status, e.code, "server words"));
      renderPage();
      const dialog = await openBuy();
      fireEvent.change(quantityInput(dialog), { target: { value: "3" } });
      await within(dialog).findByTestId("order-quote");
      fireEvent.click(submit(dialog));
      await within(dialog).findByText(e.text);
      expect(screen.getByRole("dialog", { name: "Buy Hopper 90" })).toBeTruthy();
    });
  }

  it("maps fleet.order_not_found in words", async () => {
    const { errorMessage } = await import("../model/messages");
    expect(errorMessage(new ApiError(404, "fleet.order_not_found", "x"))).toBe("This order could not be found.");
  });
});
