import { describe, expect, it } from "vitest";
import { AircraftOrder, AircraftOrderSchema, OrderQuoteSchema } from "../api/fleetApi";
import { discountPercentText, isOrderSettled, orderProgressText, orderStatusText, orderTone, quantityError, quantityOf, usesOrder } from "./orders";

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

describe("quantity bounds (1..10)", () => {
  it("accepts 1 to 10 whole aircraft", () => {
    for (const n of [1, 2, 5, 10]) expect(quantityError(String(n))).toBeNull();
    expect(quantityOf(" 3 ")).toBe(3);
  });

  it("refuses empty, fractions, 0 and 11", () => {
    expect(quantityError("")).toBe("Enter how many aircraft.");
    expect(quantityError("2.5")).toBe("Enter a whole number.");
    expect(quantityError("0")).toBe("Between 1 and 10.");
    expect(quantityError("11")).toBe("Between 1 and 10.");
    expect(quantityOf("11")).toBeNull();
  });

  it("only more than one aircraft goes through an order", () => {
    expect(usesOrder(1)).toBe(false);
    expect(usesOrder(2)).toBe(true);
  });
});

describe("discount and status", () => {
  it("shows basis points as a percentage with one decimal", () => {
    expect(discountPercentText(0)).toBe("0.0 %");
    expect(discountPercentText(150)).toBe("1.5 %");
    expect(discountPercentText(600)).toBe("6.0 %");
    expect(discountPercentText(1200)).toBe("12.0 %");
    expect(discountPercentText(1)).toBe("0.0 %");
    expect(discountPercentText(5)).toBe("0.1 %");
  });

  it("COMPLETED, REJECTED and TIMED_OUT settle; PAYMENT_PENDING and PAID keep polling", () => {
    expect(isOrderSettled("PAYMENT_PENDING")).toBe(false);
    expect(isOrderSettled("PAID")).toBe(false);
    expect(isOrderSettled("COMPLETED")).toBe(true);
    expect(isOrderSettled("REJECTED")).toBe(true);
    expect(isOrderSettled("TIMED_OUT")).toBe(true);
    expect([orderTone("PAID"), orderTone("COMPLETED"), orderTone("REJECTED"), orderTone("TIMED_OUT")]).toEqual(["busy", "good", "bad", "bad"]);
  });

  it("progress and status in words", () => {
    expect(orderProgressText({ created: 1, quantity: 3 })).toBe("1 of 3 aircraft created");
    expect(orderStatusText(order(), "Hopper 90")).toBe("Order of 3 Hopper 90 for 26,190,000 cash: waiting for the payment.");
    expect(orderStatusText(order({ status: "PAID", created: 2 }), "Hopper 90")).toBe("Order of 3 Hopper 90 for 26,190,000 cash: paid, 2 of 3 aircraft created.");
    expect(orderStatusText(order({ status: "COMPLETED", created: 3 }), "Hopper 90")).toContain("complete, 3 of 3 aircraft created.");
    expect(orderStatusText(order({ status: "REJECTED" }), "Hopper 90")).toContain("rejected, not enough cash");
    expect(orderStatusText(order({ status: "TIMED_OUT" }), "Hopper 90")).toContain("not confirmed in time");
  });
});

describe("order schemas", () => {
  it("parses a quote", () => {
    const quote = { modelId: "AM-90", quantity: 3, listPrice: 9_000_000, discountBp: 300, unitPrice: 8_730_000, total: 26_190_000, capBp: 600 };
    expect(OrderQuoteSchema.parse(quote)).toEqual(quote);
    expect(OrderQuoteSchema.safeParse({ ...quote, capBp: undefined }).success).toBe(false);
  });

  it("parses an order in every status, with and without aircraft", () => {
    for (const status of ["PAYMENT_PENDING", "PAID", "COMPLETED", "REJECTED", "TIMED_OUT"] as const) {
      expect(AircraftOrderSchema.parse(order({ status })).status).toBe(status);
    }
    expect(AircraftOrderSchema.parse(order({ status: "COMPLETED", created: 3, aircraftIds: ["a", "b", "c"] })).aircraftIds).toHaveLength(3);
  });

  it("rejects an unknown status", () => {
    expect(AircraftOrderSchema.safeParse({ ...order(), status: "CANCELLED" }).success).toBe(false);
  });
});
