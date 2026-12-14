import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as homeApi from "../../home/api/homeApi";
import * as api from "../api/operationsApi";
import { operationsKeys } from "../model/queryKeys";
import { characteristics, dailyResult } from "../testing/fixtures";
import { OperationsPage } from "./OperationsPage";

/** Round 9: the characteristics panel, the spending control and the structural figures of the results. */
function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <OperationsPage />
    </MemoryRouter>
  );
}

const GAME_NOW = "2066-09-12T10:00:00Z";
const home = (gameNow: string | null) => ({
  player: null,
  airline: null,
  wallet: null,
  gameTime: gameNow ? { now: gameNow, speed: 60 } : null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
});

beforeEach(() => {
  vi.spyOn(homeApi, "getHomeDashboard").mockResolvedValue(home(GAME_NOW));
  vi.spyOn(api, "listRouteMarkets").mockResolvedValue([]);
  vi.spyOn(api, "listResults").mockResolvedValue([]);
  vi.spyOn(api, "getCharacteristics").mockResolvedValue(characteristics());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("OperationsPage: characteristics", () => {
  it("shows the six values with their colour band, bonus in words and research share", async () => {
    renderPage();
    const vfm = await screen.findByTestId("characteristic-VALUE_FOR_MONEY");
    expect(vfm.dataset.tone).toBe("good");
    expect(vfm.textContent).toContain("640");
    expect(vfm.textContent).toContain("+2.24 % economy demand on routes under 3,000 km.");
    expect(vfm.textContent).toContain("120 from research points (19 %)");
    expect(screen.getByTestId("characteristic-COMFORT").dataset.tone).toBe("poor");
    expect(screen.getByTestId("characteristic-COMFORT").textContent).toContain("−2.4 % business and first demand.");
    expect(screen.getByTestId("characteristic-RELIABILITY").dataset.tone).toBe("average");
    expect(screen.getByTestId("characteristic-EXTRAS").textContent).toContain("+2 cash extra per passenger and leg.");
    const safety = screen.getByTestId("characteristic-SAFETY");
    expect(safety.textContent).toContain("No bonus yet.");
    expect(safety.textContent).not.toContain("research points");
    expect(within(vfm).getByText(/of 1000, good/)).toBeTruthy(); // the colour in words for screen readers
  });

  it("spending: labelled −500..+500, refuses out of range, says it applies from the next game day", async () => {
    renderPage();
    const input = (await screen.findByLabelText("Spending level")) as HTMLInputElement;
    expect(input.min).toBe("-500");
    expect(input.max).toBe("500");
    expect(screen.getByText(/A change applies from the next game day/)).toBeTruthy();
    const apply = screen.getByRole("button", { name: "Apply spending level" }) as HTMLButtonElement;
    expect(apply.disabled).toBe(true); // unchanged

    fireEvent.change(input, { target: { value: "501" } });
    expect(input.getAttribute("aria-invalid")).toBe("true");
    expect(screen.getByText("Between −500 and +500.")).toBeTruthy();
    expect(apply.disabled).toBe(true);
    fireEvent.change(input, { target: { value: "-501" } });
    expect(apply.disabled).toBe(true);
    fireEvent.change(input, { target: { value: "-500" } });
    expect(apply.disabled).toBe(false);
  });

  it("saves the level, shows the answer and the cooldown, and invalidates the route markets", async () => {
    const saved = characteristics({ spendingLevel: -100, spendingChangeableAt: "2066-09-13T00:00:00Z", bonuses: { ...characteristics().bonuses, costPercent: -1 } });
    const set = vi.spyOn(api, "setSpending").mockResolvedValue(saved);
    const { client } = renderPage();
    const invalidate = vi.spyOn(client, "invalidateQueries");
    fireEvent.change(await screen.findByLabelText("Spending level"), { target: { value: "-100" } });
    fireEvent.click(screen.getByRole("button", { name: "Apply spending level" }));
    await waitFor(() => expect(set).toHaveBeenCalledWith(-100));
    expect(await screen.findByText("Next change possible at 12:00 AM Mon 13/09/2066 (game time).")).toBeTruthy();
    expect((screen.getByLabelText("Spending level") as HTMLInputElement).disabled).toBe(true);
    expect(screen.getByText(/now −100 \(Flight costs −1 %\)/)).toBeTruthy();
    expect(invalidate.mock.calls.map((c) => JSON.stringify(c[0]?.queryKey))).toContain(JSON.stringify(operationsKeys.routes.all));
  });

  it("locks the control during the cooldown in game time", async () => {
    vi.spyOn(api, "getCharacteristics").mockResolvedValue(characteristics({ spendingChangeableAt: "2066-09-13T00:00:00Z" }));
    renderPage();
    expect(await screen.findByText(/Next change possible at 12:00 AM/)).toBeTruthy();
    await waitFor(() => expect((screen.getByLabelText("Spending level") as HTMLInputElement).disabled).toBe(true));
  });

  it("a past changeableAt does not lock", async () => {
    vi.spyOn(api, "getCharacteristics").mockResolvedValue(characteristics({ spendingChangeableAt: "2066-09-12T00:00:00Z" }));
    renderPage();
    const input = (await screen.findByLabelText("Spending level")) as HTMLInputElement;
    await waitFor(() => expect(screen.queryByText(/Next change possible/)).toBeNull());
    expect(input.disabled).toBe(false);
  });

  it("maps operations.spending_change_cooldown and shows its changeableAt", async () => {
    vi.spyOn(api, "setSpending").mockRejectedValue(new ApiError(409, "operations.spending_change_cooldown", "x", { changeableAt: "2066-09-13T00:00:00Z" }));
    renderPage();
    fireEvent.change(await screen.findByLabelText("Spending level"), { target: { value: "100" } });
    fireEvent.click(screen.getByRole("button", { name: "Apply spending level" }));
    expect((await screen.findByRole("alert")).textContent).toBe("The spending level was changed recently. Wait until the next game day.");
    expect(screen.getByText("Next change possible at 12:00 AM Mon 13/09/2066 (game time).")).toBeTruthy();
  });

  it("maps operations.spending_out_of_range", async () => {
    vi.spyOn(api, "setSpending").mockRejectedValue(new ApiError(400, "operations.spending_out_of_range", "x"));
    renderPage();
    fireEvent.change(await screen.findByLabelText("Spending level"), { target: { value: "100" } });
    fireEvent.click(screen.getByRole("button", { name: "Apply spending level" }));
    expect((await screen.findByRole("alert")).textContent).toBe("The spending level must be between −500 and +500.");
  });
});

describe("OperationsPage: results with loan charges and structural profit", () => {
  it("adds both columns when a day carries them, with a dash for days without", async () => {
    vi.spyOn(api, "listResults").mockResolvedValue([dailyResult({ gameDay: "2066-09-11", loanCharges: 3_000, structuralProfit: 122_000 }), dailyResult({ gameDay: "2066-09-10" })]);
    renderPage();
    const row = await screen.findByTestId("result-2066-09-11");
    expect(screen.getByRole("columnheader", { name: "Loan charges" })).toBeTruthy();
    expect(screen.getByRole("columnheader", { name: "Structural profit" })).toBeTruthy();
    expect(row.textContent).toContain("3,000");
    expect(row.textContent).toContain("+122,000");
    expect(screen.getByTestId("result-2066-09-10").textContent).toContain("not known");
  });

  it("keeps the round 7 columns when no day has them", async () => {
    vi.spyOn(api, "listResults").mockResolvedValue([dailyResult({ loanCharges: null, structuralProfit: null })]);
    renderPage();
    await screen.findByTestId("result-2066-09-11");
    expect(screen.queryByRole("columnheader", { name: "Loan charges" })).toBeNull();
    expect(screen.queryByRole("columnheader", { name: "Structural profit" })).toBeNull();
  });
});
