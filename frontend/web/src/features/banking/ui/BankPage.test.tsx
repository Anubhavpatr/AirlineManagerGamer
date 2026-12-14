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
import { bank, creditRating, loan, lockedBank } from "../testing/fixtures";
import { BankPage } from "./BankPage";

const quote = { annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 };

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
  vi.spyOn(api, "listBanks").mockResolvedValue([bank(), lockedBank()]);
  vi.spyOn(api, "getLoanQuote").mockResolvedValue(quote);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("BankPage: banks", () => {
  it("shows each bank's rate gauge and 7-day sparkline; a locked bank names its research with a link", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    renderPage();
    const mini = await screen.findByTestId("bank-MINIBANK");
    const gauge = within(mini).getByRole("meter", { name: "Minibank rate today" });
    expect(gauge.getAttribute("aria-valuetext")).toBe("12 %, between 8 % and 16 %");
    expect(within(mini).getByText("Average today")).toBeTruthy();
    expect(within(mini).getByRole("img").getAttribute("aria-label")).toBe("Rate over the last 7 days, rising: 10 %, 10.5 %, 11 %, 11.5 %, 11.8 %, 11.9 %, 12 %");
    expect(within(mini).getByText("1,500,000 cash")).toBeTruthy();

    const harbour = screen.getByTestId("bank-HARBOUR");
    expect(within(harbour).getByText("Locked")).toBeTruthy();
    const link = await within(harbour).findByRole("link", { name: "Bank I" }); // GEN-BANK-1 by name
    expect(link.getAttribute("href")).toBe("/research");
    expect(within(harbour).queryByRole("button")).toBeNull();
    expect(await screen.findByText("No loan yet.")).toBeTruthy();
  });

  it("shows a load error with Try again", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    vi.spyOn(api, "listBanks").mockRejectedValueOnce(new ApiError(503, "http.503", "Service unavailable")).mockResolvedValue([bank()]);
    renderPage();
    expect((await screen.findByRole("alert")).textContent).toBe("Service unavailable");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByTestId("bank-MINIBANK")).toBeTruthy();
  });
});

describe("BankPage: new loan", () => {
  it("quotes live while typing, then takes the loan and polls it until it is paid out", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValueOnce([]).mockResolvedValue([loan({ loanId: "l-9" })]);
    const take = vi.spyOn(api, "takeLoan").mockResolvedValue({ loanId: "l-9", status: "PENDING_DISBURSEMENT", principal: 1_000_000, annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 });
    vi.spyOn(api, "getLoan").mockResolvedValueOnce(loan({ loanId: "l-9", status: "PENDING_DISBURSEMENT" })).mockResolvedValue(loan({ loanId: "l-9" }));
    renderPage();
    const form = await screen.findByRole("form", { name: "Loan from Minibank" });
    expect(within(form).getByText("Enter an amount to see the cost of the loan.")).toBeTruthy();
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "5000" } });
    expect(within(form).getByText("Borrow at least 10,000 cash.")).toBeTruthy();
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "1000000" } });
    fireEvent.change(within(form).getByLabelText("Term"), { target: { value: "4" } });
    const preview = within(form).getByTestId("loan-quote");
    await waitFor(() => expect(within(preview).getByText("252,308 cash")).toBeTruthy());
    expect(within(preview).getByText("12 % a year")).toBeTruthy();
    expect(within(preview).getByText("1,009,230 cash")).toBeTruthy();
    expect(api.getLoanQuote).toHaveBeenLastCalledWith({ bankId: "MINIBANK", principal: 1_000_000, termWeeks: 4 });

    fireEvent.click(within(form).getByRole("button", { name: "Borrow 1,000,000 cash" }));
    await waitFor(() => expect(take).toHaveBeenCalledWith({ bankId: "MINIBANK", principal: 1_000_000, termWeeks: 4 }));
    const card = await screen.findByTestId("loan-l-9");
    await waitFor(() => expect(within(card).getByText("Active")).toBeTruthy());
  });

  it.each([
    ["banking.amount_over_limit", "This bank will not lend that much: it is over what you can still borrow there."],
    ["banking.bank_locked", "This bank is locked. Finish its research first."],
    ["banking.invalid_term", "This bank does not offer that term. Pick one of its terms."]
  ])("maps %s in the form", async (code, text) => {
    vi.spyOn(api, "listLoans").mockResolvedValue([]);
    vi.spyOn(api, "takeLoan").mockRejectedValue(new ApiError(409, code, "raw"));
    renderPage();
    const form = await screen.findByRole("form", { name: "Loan from Minibank" });
    fireEvent.change(within(form).getByLabelText("Amount to borrow"), { target: { value: "20000" } });
    fireEvent.click(within(form).getByRole("button", { name: "Borrow 20,000 cash" }));
    expect((await within(form).findByRole("alert")).textContent).toBe(text);
  });

  it("warns about a defaulted loan and blocks new loans", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan({ status: "DEFAULTED", consecutiveMisses: 3 })]);
    renderPage();
    expect((await screen.findAllByRole("alert"))[0]!.textContent).toMatch(/A loan is in default\..*New loans are blocked/);
    const form = screen.getByRole("form", { name: "Loan from Minibank" });
    expect((within(form).getByLabelText("Amount to borrow") as HTMLInputElement).disabled).toBe(true);
    expect(within(screen.getByTestId("loan-l-1")).getByText("In default")).toBeTruthy();
  });
});

describe("BankPage: loans", () => {
  it("shows installments on demand", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan()]);
    vi.spyOn(api, "getLoan").mockResolvedValue(loan({ installments: [{ installment: 1, amount: 252_308, status: "PAID" }, { installment: 2, amount: 252_308, status: "MISSED", penalty: 12_615 }] }));
    renderPage();
    const card = await screen.findByTestId("loan-l-1");
    const toggle = within(card).getByRole("button", { name: "Show installments" });
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    fireEvent.click(toggle);
    const table = await within(card).findByRole("table");
    expect(within(table).getByText("Missed")).toBeTruthy();
    expect(within(table).getByText("12,615")).toBeTruthy();
    expect(within(card).getByRole("button", { name: "Hide installments" }).getAttribute("aria-expanded")).toBe("true");
  });

  it("repays part with the new weekly payment shown, and repays all after a confirm", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan({ remaining: 1_000_000, weeksLeft: 4 })]);
    const repay = vi.spyOn(api, "repayLoan").mockResolvedValue({ loanId: "l-1" });
    const all = vi.spyOn(api, "repayAll").mockResolvedValue({ loanId: "l-1" });
    vi.spyOn(api, "getLoan").mockResolvedValue(loan({ remaining: 0, status: "CLOSED", paymentPending: false }));
    renderPage();
    const card = await screen.findByTestId("loan-l-1");
    fireEvent.change(within(card).getByLabelText("Repay part of the loan"), { target: { value: "200000" } });
    expect(within(card).getByText("New weekly payment: 200,000 cash.")).toBeTruthy(); // ceil(800,000 / 4)
    fireEvent.click(within(card).getByRole("button", { name: "Repay" }));
    await waitFor(() => expect(repay).toHaveBeenCalledWith("l-1", 200_000));

    await waitFor(() => expect((within(card).getByRole("button", { name: /^Repay all/ }) as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(within(card).getByRole("button", { name: /^Repay all/ }));
    const confirm = within(card).getByRole("group", { name: "Confirm full repayment" });
    expect(all).not.toHaveBeenCalled();
    fireEvent.click(within(confirm).getByRole("button", { name: "Repay all" }));
    await waitFor(() => expect(all).toHaveBeenCalledWith("l-1"));
  });

  it("shortens through a dialog that previews the new weekly payment", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan({ remaining: 1_000_000, weeksLeft: 4, weeklyPayment: 250_000 })]);
    const shorten = vi.spyOn(api, "shortenLoan").mockResolvedValue(loan({ remaining: 1_000_000, weeksLeft: 3, weeklyPayment: 333_334 }));
    renderPage();
    fireEvent.click(within(await screen.findByTestId("loan-l-1")).getByRole("button", { name: "Shorten the term" }));
    const dialog = screen.getByRole("dialog", { name: "Shorten the loan from Minibank" });
    const input = within(dialog).getByLabelText("Weeks to remove");
    expect(within(dialog).getByTestId("shorten-preview").textContent).toBe("New weekly payment: 333,334 cash for 3 weeks.");
    fireEvent.change(input, { target: { value: "3" } });
    expect(within(dialog).getByTestId("shorten-preview").textContent).toBe("New weekly payment: 1,000,000 cash for 1 week.");
    fireEvent.change(input, { target: { value: "4" } });
    expect(within(dialog).getByTestId("shorten-preview").textContent).toBe("Remove 1 to 3 weeks.");
    expect((within(dialog).getByRole("button", { name: "Shorten the term" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.change(input, { target: { value: "1" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Shorten the term" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(shorten).toHaveBeenCalledWith("l-1", 1);
    expect(screen.getByText("The loan is 1 week shorter.")).toBeTruthy();
  });

  it("maps banking.payment_pending on a loan action", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValue([loan()]);
    vi.spyOn(api, "repayAll").mockRejectedValue(new ApiError(409, "banking.payment_pending", "raw"));
    renderPage();
    const card = await screen.findByTestId("loan-l-1");
    fireEvent.click(within(card).getByRole("button", { name: /^Repay all/ }));
    fireEvent.click(within(within(card).getByRole("group", { name: "Confirm full repayment" })).getByRole("button", { name: "Repay all" }));
    expect((await within(card).findByRole("alert")).textContent).toBe("A payment on this loan is still being processed. Try again once it has settled.");
  });
});
