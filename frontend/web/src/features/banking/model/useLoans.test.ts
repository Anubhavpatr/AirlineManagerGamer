import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import { walletKeys } from "../../wallet/model/queryKeys";
import * as api from "../api/bankingApi";
import { loan } from "../testing/fixtures";
import { bankingKeys } from "./queryKeys";
import { useLoanQuote } from "./useLoanQuote";
import { useLoans } from "./useLoans";

const poll = { intervalMs: 1000, timeoutMs: 5000 };
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));
const request = { bankId: "MINIBANK", principal: 1_000_000, termWeeks: 4 };
const accepted = { loanId: "l-9", status: "PENDING_DISBURSEMENT" as const, principal: 1_000_000, annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 };

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

function markFresh(client: ReturnType<typeof renderHookWithClient>["client"]) {
  client.setQueryData(walletKeys.me(), { cash: 1 });
  client.setQueryData(homeKeys.dashboard(), { cached: true });
  client.setQueryData(bankingKeys.banks.list(), []);
}

describe("useLoans: polls", () => {
  it("takes a loan, lists it as being paid out at once, polls until ACTIVE, then stops and invalidates wallet, banks and loans", async () => {
    const list = vi.spyOn(api, "listLoans").mockResolvedValueOnce([]).mockResolvedValue([loan({ loanId: "l-9", status: "ACTIVE" })]);
    vi.spyOn(api, "takeLoan").mockResolvedValue(accepted);
    const getLoan = vi
      .spyOn(api, "getLoan")
      .mockResolvedValueOnce(loan({ loanId: "l-9", status: "PENDING_DISBURSEMENT" }))
      .mockResolvedValue(loan({ loanId: "l-9", status: "ACTIVE" }));
    const { result, client } = renderHookWithClient(() => useLoans(poll));
    await tick();
    markFresh(client);

    let error: ApiError | null = new ApiError(0, "x", "x");
    await act(async () => {
      error = await result.current.take(request);
    });
    expect(error).toBeNull();
    const loans = () => (result.current.state.status === "ready" ? result.current.state.loans : []);
    expect(loans()[0]).toMatchObject({ loanId: "l-9", status: "PENDING_DISBURSEMENT", remaining: 1_009_230, weeksLeft: 4 });
    expect(result.current.waiting.has("l-9")).toBe(true);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
    expect(client.getQueryState(bankingKeys.banks.list())?.isInvalidated).toBe(true);

    markFresh(client);
    await tick(1000);
    expect(getLoan).toHaveBeenCalledTimes(1);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(false);
    await tick(1000);
    expect(loans()[0]!.status).toBe("ACTIVE");
    expect(result.current.waiting.has("l-9")).toBe(false);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true); // the principal arrived
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    expect(client.getQueryState(bankingKeys.banks.list())?.isInvalidated).toBe(true);
    expect(list.mock.calls.length).toBeGreaterThanOrEqual(2); // the list is re-read
    await tick(10_000);
    expect(getLoan).toHaveBeenCalledTimes(2); // the stop condition
  });

  it("polls a loan found PENDING_DISBURSEMENT on load", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValueOnce([loan({ status: "PENDING_DISBURSEMENT" })]).mockResolvedValue([loan()]);
    const getLoan = vi.spyOn(api, "getLoan").mockResolvedValue(loan());
    renderHookWithClient(() => useLoans(poll));
    await tick();
    await tick(1000);
    expect(getLoan).toHaveBeenCalledWith("l-1");
    await tick(10_000);
    expect(getLoan).toHaveBeenCalledOnce();
  });

  it("follows a partial repayment until the wallet has answered (paymentPending false)", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValueOnce([loan()]).mockResolvedValue([loan({ remaining: 909_230, weeklyPayment: 227_308 })]);
    const repay = vi.spyOn(api, "repayLoan").mockResolvedValue({ loanId: "l-1", requestId: "q" });
    const getLoan = vi
      .spyOn(api, "getLoan")
      .mockResolvedValueOnce(loan({ paymentPending: true }))
      .mockResolvedValue(loan({ paymentPending: false, remaining: 909_230, weeklyPayment: 227_308 }));
    const { result, client } = renderHookWithClient(() => useLoans(poll));
    await tick();
    markFresh(client);
    await act(async () => void (await result.current.act({ kind: "repay", loanId: "l-1", amount: 100_000 })));
    expect(repay).toHaveBeenCalledWith("l-1", 100_000);
    expect(result.current.waiting.has("l-1")).toBe(true);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
    await tick(1000);
    expect(result.current.waiting.has("l-1")).toBe(true);
    await tick(1000);
    expect(result.current.waiting.has("l-1")).toBe(false);
    expect(result.current.state.status === "ready" && result.current.state.loans[0]!.remaining).toBe(909_230);
    await tick(10_000);
    expect(getLoan).toHaveBeenCalledTimes(2);
  });

  it("without paymentPending, a repay-all settles when the loan is CLOSED; a slow one says so", async () => {
    const { paymentPending: _p, ...bare } = loan();
    vi.spyOn(api, "listLoans").mockResolvedValue([bare]);
    vi.spyOn(api, "repayAll").mockResolvedValue({ loanId: "l-1" });
    const getLoan = vi.spyOn(api, "getLoan").mockResolvedValue(bare);
    const { result } = renderHookWithClient(() => useLoans(poll));
    await tick();
    await act(async () => void (await result.current.act({ kind: "repayAll", loanId: "l-1" })));
    await tick(6000);
    expect(result.current.slow.has("l-1")).toBe(true); // remaining unchanged: still processing
    getLoan.mockResolvedValue({ ...bare, status: "CLOSED", remaining: 0 });
    act(() => result.current.recheck("l-1"));
    await tick(1000);
    expect(result.current.waiting.has("l-1")).toBe(false);
    expect(result.current.slow.has("l-1")).toBe(false);
  });

  it("shortens (200): writes the answer and invalidates the wallet and loans", async () => {
    vi.spyOn(api, "listLoans").mockResolvedValueOnce([loan()]).mockResolvedValue([loan({ weeksLeft: 3, weeklyPayment: 336_410 })]);
    vi.spyOn(api, "shortenLoan").mockResolvedValue(loan({ weeksLeft: 3, weeklyPayment: 336_410 }));
    const { result, client } = renderHookWithClient(() => useLoans(poll));
    await tick();
    markFresh(client);
    await act(async () => void (await result.current.act({ kind: "shorten", loanId: "l-1", weeks: 1 })));
    expect(client.getQueryData<api.Loan[]>(bankingKeys.loans.list())![0]!.weeklyPayment).toBe(336_410);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
  });
});

describe("useLoanQuote: debounced", () => {
  it("asks once the draft has been still for the debounce, never for an invalid draft, and caches per draft", async () => {
    const quote = vi.spyOn(api, "getLoanQuote").mockResolvedValue({ annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 });
    const { result, rerender } = renderHookWithClient((r: api.LoanRequest | null) => useLoanQuote(r, 400), { initialProps: null as api.LoanRequest | null });
    expect(result.current.status).toBe("idle");
    rerender({ ...request, principal: 100_000 });
    await tick(200);
    rerender({ ...request, principal: 1_000_000 });
    await tick(200);
    expect(quote).not.toHaveBeenCalled();
    expect(result.current.status).toBe("loading");
    await tick(250);
    expect(quote).toHaveBeenCalledOnce();
    expect(quote).toHaveBeenCalledWith(request);
    expect(result.current).toEqual({ status: "ready", quote: { annualRateBp: 1200, charges: 9_230, total: 1_009_230, weeklyPayment: 252_308 } });
    rerender(null);
    expect(result.current.status).toBe("idle");
    rerender(request);
    await tick(450);
    expect(quote).toHaveBeenCalledOnce(); // cached for STALE_TIME.quote
  });
});
