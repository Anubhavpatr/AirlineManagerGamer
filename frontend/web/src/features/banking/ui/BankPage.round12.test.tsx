import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as operationsApi from "../../operations/api/operationsApi";
import { forecast } from "../../operations/testing/fixtures";
import * as researchApi from "../../research/api/researchApi";
import { overview } from "../../research/testing/fixtures";
import * as walletApi from "../../wallet/api/walletApi";
import * as api from "../api/bankingApi";
import { bank, creditRating, loan, lockedBank, marketQuote } from "../testing/fixtures";
import { BankPage } from "./BankPage";

/** Round 12 (brief Part 3): the Market loans section of /bank and the loans' kind and forecast. */
function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <BankPage pollOptions={{ intervalMs: 20, timeoutMs: 10_000 }} quoteDebounceMs={10} />
    </MemoryRouter>
  );
}

const accepted = {
  loanId: "m-1",
  status: "PENDING_DISBURSEMENT" as const,
  principal: 100_000,
  annualRateBp: 1300,
  charges: 1_000,
  total: 101_000,
  weeklyPayment: 25_250,
  kind: "MARKET" as const,
  forecast: { forecastGameDay: "2066-12-23", forecast: 14_485, actual: null, scoreChange: null }
};

beforeEach(() => {
  vi.spyOn(walletApi, "getWallet").mockResolvedValue({ playerId: "p", cash: 5_000_000, credits: 0, prestige: 0, researchPoints: 0 });
  vi.spyOn(researchApi, "getResearchOverview").mockResolvedValue(overview());
  vi.spyOn(api, "listBanks").mockResolvedValue([bank(), lockedBank()]);
  vi.spyOn(api, "getLoanQuote").mockResolvedValue({ annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 });
  vi.spyOn(api, "getMarketQuote").mockResolvedValue(marketQuote());
  vi.spyOn(operationsApi, "getForecast").mockResolvedValue(forecast());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const marketForm = () => screen.findByRole("form", { name: "Market loan" });

describe("BankPage: the rating card", () => {
  it("shows the rating and its word, the score bar, capacity and outstanding, and no judgement yet", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating({ marketOutstanding: 100_000 }));
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    const card = await screen.findByTestId("rating-card");
    expect(within(card).getByTestId("rating").textContent).toBe("BB");
    expect(card.textContent).toContain("Fair");
    const bar = within(card).getByRole("meter", { name: "Credit score towards the next rating" });
    expect(bar.getAttribute("aria-valuetext")).toBe("Score 25: 5 points to BBB (at 30).");
    expect(bar.getAttribute("aria-valuemin")).toBe("20");
    expect(bar.getAttribute("aria-valuemax")).toBe("30");
    expect(within(card).getByText("Market capacity").nextElementSibling?.textContent).toBe("500,000 cash");
    expect(within(card).getByText("Borrowed on the markets").nextElementSibling?.textContent).toBe("100,000 cash");
    expect(within(card).getByText("Left to borrow").nextElementSibling?.textContent).toBe("400,000 cash");
    expect(card.textContent).toContain("No forecast judged yet.");
  });

  it("shows the pending forecast and the last judgements with their score change and rating after", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(
      creditRating({
        rating: "B",
        score: 15,
        ratingFloor: 10,
        nextRatingAt: 20,
        pending: { loanId: "m-2", forecastGameDay: "2066-12-30", forecast: 9_000 },
        judgements: [
          { loanId: "m-1", forecastGameDay: "2066-12-23", forecast: 12_000, actual: null, scoreChange: -10, ratingAfter: "B" },
          { loanId: "m-0", forecastGameDay: "2066-12-15", forecast: 12_000, actual: 12_500, scoreChange: 4, ratingAfter: "BB" }
        ]
      })
    );
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    const pending = await screen.findByTestId("rating-pending");
    expect(pending.textContent).toBe("Forecast waiting for its day: 9,000 cash on 2066-12-30. No new market loan until it is judged.");
    const rows = within(screen.getByTestId("judgements")).getAllByRole("row").slice(1);
    expect(rows[0]!.textContent).toBe("2066-12-2312,000No resultNo result that day: counted as a large shortfall−10B");
    expect(rows[1]!.textContent).toBe("2066-12-1512,00012,500Forecast met closely+4BB");
    // While a forecast is pending the form says why it cannot be sent.
    const form = await marketForm();
    expect(within(form).getByTestId("market-draft-error").textContent).toMatch(/not been judged/);
  });

  it("AAA: the bar is full and says it is the top rating", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating({ rating: "AAA", score: 65, ratingFloor: 60, nextRatingAt: null, marketCapacity: 4_000_000 }));
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    expect((await screen.findByTestId("score-text")).textContent).toBe("Score 65: the top rating.");
  });
});

describe("BankPage: the market-loan form", () => {
  it("prefills the forecast with the today + 8 estimate, quotes, and sends the loan; loans, rating, Home and wallet invalidated", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    const listed = loan({ loanId: "m-1", status: "PENDING_DISBURSEMENT", kind: "MARKET", forecast: accepted.forecast });
    // Once taken, the server lists the market loan.
    vi.spyOn(api, "listLoans").mockResolvedValueOnce([]).mockResolvedValue([listed]);
    const take = vi.spyOn(api, "takeMarketLoan").mockResolvedValue(accepted);
    vi.spyOn(api, "getLoan").mockResolvedValue({ ...listed, status: "ACTIVE" });
    const { client } = renderPage();
    const form = await marketForm();
    const forecastInput = within(form).getByLabelText("Your structural profit forecast, 8 game days ahead") as HTMLInputElement;
    await waitFor(() => expect(forecastInput.value).toBe("14485"));
    expect(within(form).getByTestId("forecast-hint").textContent).toContain("Our estimate: 14,485 cash.");

    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "100000" } });
    fireEvent.change(within(form).getByLabelText("Term"), { target: { value: "4" } });
    const quote = within(form).getByTestId("market-quote");
    await waitFor(() => expect(quote.textContent).toContain("13 % a year (BB: +1 %)"));
    expect(quote.textContent).toContain("Judged on2066-12-23");
    expect(api.getMarketQuote).toHaveBeenLastCalledWith({ bankId: "MINIBANK", principal: 100_000, termWeeks: 4 });

    // The wallet, the rating and the loans are on screen (re-read at once); Home is not (marked invalid).
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    const reads = { wallet: vi.mocked(walletApi.getWallet).mock.calls.length, rating: vi.mocked(api.getRating).mock.calls.length, loans: vi.mocked(api.listLoans).mock.calls.length };
    fireEvent.click(within(form).getByRole("button", { name: "Borrow 100,000 cash on the markets" }));
    await waitFor(() => expect(take).toHaveBeenCalledWith({ bankId: "MINIBANK", principal: 100_000, termWeeks: 4, forecast: 14_485 }));
    expect(await screen.findByText(/Market loan of 100,000 cash from Minibank requested, with a forecast of 14,485 cash./)).toBeTruthy();
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    await waitFor(() => {
      expect(vi.mocked(walletApi.getWallet).mock.calls.length).toBeGreaterThan(reads.wallet);
      expect(vi.mocked(api.getRating).mock.calls.length).toBeGreaterThan(reads.rating);
      expect(vi.mocked(api.listLoans).mock.calls.length).toBeGreaterThan(reads.loans);
    });
    // The new loan is listed as a market loan with its forecast.
    const card = await screen.findByTestId("loan-m-1");
    expect(within(card).getByTestId("loan-kind").textContent).toBe("Market loan");
    expect(within(card).getByTestId("loan-forecast").textContent).toBe("Forecast for 2066-12-23: 14,485 cash, judged on that day.");
  });

  it("sends the forecast the player typed (negative allowed) instead of the estimate", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    const take = vi.spyOn(api, "takeMarketLoan").mockResolvedValue(accepted);
    vi.spyOn(api, "getLoan").mockResolvedValue(loan({ loanId: "m-1" }));
    renderPage();
    const form = await marketForm();
    const forecastInput = within(form).getByLabelText("Your structural profit forecast, 8 game days ahead") as HTMLInputElement;
    await waitFor(() => expect(forecastInput.value).toBe("14485"));
    fireEvent.change(forecastInput, { target: { value: "-2000" } });
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "50000" } });
    fireEvent.click(within(form).getByRole("button", { name: "Borrow 50,000 cash on the markets" }));
    await waitFor(() => expect(take).toHaveBeenCalledWith({ bankId: "MINIBANK", principal: 50_000, termWeeks: 4, forecast: -2_000 }));
  });

  it("refuses more than the capacity left before asking the server", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating({ marketOutstanding: 450_000 }));
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    const form = await marketForm();
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "100000" } });
    expect(within(form).getByTestId("market-draft-error").textContent).toBe("Your rating lets you borrow at most 50,000 cash more on the markets.");
    expect((within(form).getByRole("button", { name: "Borrow on the markets" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it.each([
    [new ApiError(409, "banking.market_capacity_exceeded", "raw", { capacity: 500_000, outstanding: 450_000 }), "capacity 500,000 cash, 450,000 already borrowed, 50,000 left."],
    [new ApiError(409, "banking.no_results_yet", "raw"), "The markets need a structural profit of the last 7 game days to lend. Fly for a day first."],
    [new ApiError(409, "banking.forecast_pending", "raw"), "Your last market loan's forecast has not been judged yet. Take a new market loan once its day has passed."],
    [new ApiError(400, "banking.invalid_forecast", "raw"), "Enter your forecast as a whole amount of cash (it may be negative)."],
    [new ApiError(409, "banking.bank_locked", "raw"), "This bank is locked. Finish its research first."],
    [new ApiError(404, "banking.bank_not_found", "raw"), "This bank does not exist. Pick one of the banks above."]
  ])("maps %s to words", async (error, text) => {
    const rating = vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    vi.spyOn(api, "takeMarketLoan").mockRejectedValue(error);
    renderPage();
    const form = await marketForm();
    await waitFor(() => expect((within(form).getByLabelText("Your structural profit forecast, 8 game days ahead") as HTMLInputElement).value).toBe("14485"));
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "100000" } });
    fireEvent.click(within(form).getByRole("button", { name: "Borrow 100,000 cash on the markets" }));
    expect((await within(form).findByRole("alert")).textContent).toContain(text);
    if (error.code === "banking.market_capacity_exceeded" || error.code === "banking.forecast_pending") await waitFor(() => expect(rating.mock.calls.length).toBeGreaterThan(1));
  });

  it("shows the quote's error in words", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    vi.spyOn(api, "getMarketQuote").mockRejectedValue(new ApiError(409, "banking.no_results_yet", "raw"));
    renderPage();
    const form = await marketForm();
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "100000" } });
    await waitFor(() => expect(within(form).getByTestId("market-quote").textContent).toContain("The markets need a structural profit"));
  });
});

describe("BankPage: the structural forecast and the loans list", () => {
  it("shows the forecast table with yesterday marked Actual", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    const table = await screen.findByTestId("forecast-table");
    const rows = within(table).getAllByRole("row").slice(1);
    expect(rows).toHaveLength(4);
    expect(within(rows[0]!).getByRole("rowheader").textContent).toBe("Yesterday (Actual)");
  });

  it("no game day yet: an empty forecast and no prefill", async () => {
    vi.spyOn(operationsApi, "getForecast").mockResolvedValue({ gameDay: null, days: [] });
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    expect(await screen.findByTestId("forecast-empty")).toBeTruthy();
    const form = await marketForm();
    expect((within(form).getByLabelText("Your structural profit forecast, 8 game days ahead") as HTMLInputElement).value).toBe("");
    expect(within(form).getByTestId("forecast-hint").textContent).toContain("No estimate yet.");
  });

  it("lists each loan's kind, and a judged market loan's forecast", async () => {
    vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
    vi.spyOn(api, "listLoans").mockResolvedValue([
      loan({ loanId: "m-1", kind: "MARKET", forecast: { forecastGameDay: "2066-12-23", forecast: 12_000, actual: 11_900, scoreChange: -2 } }),
      loan({ loanId: "e-1", kind: "EXPRESS", forecast: null }),
      loan({ loanId: "old" })
    ]);
    renderPage();
    const market = await screen.findByTestId("loan-m-1");
    expect(within(market).getByTestId("loan-kind").textContent).toBe("Market loan");
    expect(within(market).getByTestId("loan-forecast").textContent).toBe("Forecast for 2066-12-23: 12,000 cash; actual 11,900 cash. Small shortfall (−2).");
    expect(within(screen.getByTestId("loan-e-1")).getByTestId("loan-kind").textContent).toBe("Express loan");
    expect(within(screen.getByTestId("loan-e-1")).queryByTestId("loan-forecast")).toBeNull();
    expect(within(screen.getByTestId("loan-old")).getByTestId("loan-kind").textContent).toBe("Express loan");
  });
});
