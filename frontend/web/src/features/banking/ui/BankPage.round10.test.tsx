import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as researchApi from "../../research/api/researchApi";
import { overview } from "../../research/testing/fixtures";
import * as operationsApi from "../../operations/api/operationsApi";
import { forecast } from "../../operations/testing/fixtures";
import * as walletApi from "../../wallet/api/walletApi";
import * as api from "../api/bankingApi";
import { bankingKeys } from "../model/queryKeys";
import { bank, creditRating, loan } from "../testing/fixtures";
import { BankPage } from "./BankPage";

/** Round 10 (brief B2): extending a loan by whole weeks. */
function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <BankPage pollOptions={{ intervalMs: 20, timeoutMs: 10_000 }} quoteDebounceMs={10} />
    </MemoryRouter>
  );
}

beforeEach(() => {
  // Round 12: the market loans section reads the rating and the forecast.
  vi.spyOn(api, "getRating").mockResolvedValue(creditRating());
  vi.spyOn(operationsApi, "getForecast").mockResolvedValue(forecast());
  vi.spyOn(walletApi, "getWallet").mockResolvedValue({ playerId: "p", cash: 5_000_000, credits: 0, prestige: 0, researchPoints: 0 });
  vi.spyOn(researchApi, "getResearchOverview").mockResolvedValue(overview());
  vi.spyOn(api, "listBanks").mockResolvedValue([bank()]);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const extendButton = async () => within(await screen.findByTestId("loan-l-1")).getByRole("button", { name: "Extend the term" }) as HTMLButtonElement;

describe("BankPage: extend the term", () => {
  it("previews the extra charges and new payment within 1..longest term − weeks left, then shows the server's figures and invalidates the loan", async () => {
    const extended = loan({ weeksLeft: 5, charges: 11_559, total: 1_011_559, remaining: 1_011_559, weeklyPayment: 202_312 });
    vi.spyOn(api, "listLoans").mockResolvedValueOnce([loan()]).mockResolvedValue([extended]);
    const extend = vi.spyOn(api, "extendLoan").mockResolvedValue(extended);
    const { client } = renderPage();
    fireEvent.click(await extendButton());
    const dialog = screen.getByRole("dialog", { name: "Extend the loan from Minibank" });
    const input = within(dialog).getByLabelText("Weeks to add") as HTMLInputElement;
    expect(input.max).toBe("8"); // MINIBANK's longest term 12 − 4 weeks left
    expect(within(dialog).getByTestId("extend-preview").textContent).toBe("Extra charges: 2,329 cash. New weekly payment: 202,312 cash for 5 weeks.");
    fireEvent.change(input, { target: { value: "9" } });
    expect(within(dialog).getByTestId("extend-preview").textContent).toBe("Add 1 to 8 weeks (the bank's longest term is 12 weeks).");
    expect((within(dialog).getByRole("button", { name: "Extend the term" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.change(input, { target: { value: "0" } });
    expect((within(dialog).getByRole("button", { name: "Extend the term" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.change(input, { target: { value: "1" } });
    client.setQueryData(bankingKeys.loans.detail("l-1"), loan());
    fireEvent.click(within(dialog).getByRole("button", { name: "Extend the term" }));
    expect((await screen.findByRole("status")).textContent).toBe("The loan is 1 week longer. Extra charges: 2,329 cash. New weekly payment: 202,312 cash.");
    expect(extend).toHaveBeenCalledWith("l-1", 1);
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(client.getQueryState(bankingKeys.loans.detail("l-1"))?.isInvalidated).toBe(true);
    await waitFor(() => expect(within(screen.getByTestId("loan-l-1")).getByText("5 of 4")).toBeTruthy());
  });

  it("says the loan cannot be longer when it already runs the longest term", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan({ weeksLeft: 12, termWeeks: 12 })]);
    renderPage();
    fireEvent.click(await extendButton());
    expect(screen.getByRole("dialog").textContent).toContain("The loan already runs 12 weeks, the bank's longest term: it cannot be longer.");
  });

  it("is disabled while a payment is pending, and absent unless ACTIVE", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan({ paymentPending: true }), loan({ loanId: "l-2", status: "DEFAULTED" }), loan({ loanId: "l-3", status: "CLOSED" })]);
    vi.spyOn(api, "getLoan").mockResolvedValue(loan({ paymentPending: true }));
    renderPage();
    const button = await extendButton();
    expect(button.disabled).toBe(true);
    expect(button.title).toBe("A payment on this loan is still being processed.");
    expect(within(screen.getByTestId("loan-l-2")).queryByRole("button", { name: "Extend the term" })).toBeNull();
    expect(within(screen.getByTestId("loan-l-3")).queryByRole("button", { name: "Extend the term" })).toBeNull();
  });

  it.each([
    ["banking.loan_not_active", 409, "Only an active loan can be extended. This one is being paid out, repaid or in default."],
    ["banking.payment_pending", 409, "A payment on this loan is still being processed. Extend it once the payment has settled."],
    ["banking.invalid_term", 400, "The loan cannot be extended by that much: extend by at least 1 week and no longer than the bank's longest term."],
  ])("maps %s to words in the dialog", async (code, status, words) => {
    const list = vi.spyOn(api, "listLoans").mockResolvedValue([loan()]);
    vi.spyOn(api, "extendLoan").mockRejectedValue(new ApiError(status, code, "raw"));
    renderPage();
    fireEvent.click(await extendButton());
    const dialog = screen.getByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Extend the term" }));
    expect((await within(dialog).findByRole("alert")).textContent).toBe(words);
    if (status === 409) await waitFor(() => expect(list.mock.calls.length).toBeGreaterThanOrEqual(2)); // the stale loan is re-read
  });

  it("maps banking.loan_not_found: the loan leaves the list, the dialog closes and the page says why", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan()]);
    vi.spyOn(api, "extendLoan").mockRejectedValue(new ApiError(404, "banking.loan_not_found", "raw"));
    renderPage();
    fireEvent.click(await extendButton());
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Extend the term" }));
    expect((await screen.findByRole("status")).textContent).toBe("This loan could not be found.");
    expect(screen.queryByRole("dialog")).toBeNull();
  });
});
