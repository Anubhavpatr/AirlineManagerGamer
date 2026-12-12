import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as walletApi from "../../wallet/api/walletApi";
import { walletKeys } from "../../wallet/model/queryKeys";
import * as api from "../api/researchApi";
import { conversion, item, lab, overview, walletSample } from "../testing/fixtures";
import { researchKeys } from "./queryKeys";
import { useLab } from "./useLab";
import { applyRead, useResearch } from "./useResearch";

const polls = { payment: { intervalMs: 1000, timeoutMs: 5000 }, completion: { intervalMs: 2000, timeoutMs: 10_000 } };
const T0 = Date.parse("2026-12-13T10:00:00Z");
const iso = (ms: number) => new Date(ms).toISOString();
const tick = (ms = 0) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: false });
  vi.setSystemTime(T0);
  vi.spyOn(walletApi, "getWallet").mockResolvedValue(walletSample);
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

function freshWallet(client: ReturnType<typeof renderHookWithClient>["client"]) {
  client.setQueryData(walletKeys.me(), walletSample);
  client.setQueryData(homeKeys.dashboard(), { cached: true });
}

describe("useResearch: start and the active research poll", () => {
  it("starts, polls the payment until IN_PROGRESS, reads nothing during the countdown, then polls until DONE", async () => {
    let server = overview();
    const getOverview = vi.spyOn(api, "getResearchOverview").mockImplementation(async () => server);
    const start = vi.spyOn(api, "startResearch").mockResolvedValue({ researchId: "GEN-BANK-1", requestId: "q", status: "PAYMENT_PENDING" });
    const completesAt = T0 + 1000 + 60_000;
    const getResearch = vi
      .spyOn(api, "getResearch")
      .mockResolvedValueOnce(item({ status: "PAYMENT_PENDING" }))
      .mockResolvedValueOnce(item({ status: "IN_PROGRESS", startedAt: iso(T0 + 1000), completesAt: iso(completesAt) }))
      .mockResolvedValueOnce(item({ status: "IN_PROGRESS", completesAt: iso(completesAt) }))
      .mockResolvedValue(item({ status: "DONE", completesAt: iso(completesAt) }));
    const { result, client } = renderHookWithClient(() => useResearch(polls));
    await tick();
    expect(result.current.overview.status).toBe("ready");
    freshWallet(client);

    let error: ApiError | null = new ApiError(0, "x", "x");
    await act(async () => {
      error = await result.current.start("GEN-BANK-1");
    });
    expect(error).toBeNull();
    expect(start).toHaveBeenCalledWith("GEN-BANK-1");
    const data = () => (result.current.overview.status === "ready" ? result.current.overview.data : null);
    expect(data()?.active).toEqual({ researchId: "GEN-BANK-1", status: "PAYMENT_PENDING", completesAt: null });
    expect(data()?.items[0]!.status).toBe("PAYMENT_PENDING");
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true); // research: and wallet
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);

    await tick(1000); // payment poll, read 1: still pending
    expect(getResearch).toHaveBeenCalledTimes(1);
    await tick(1000); // read 2: IN_PROGRESS → the countdown, no more reads
    expect(data()?.active).toMatchObject({ status: "IN_PROGRESS", completesAt: iso(completesAt) });
    const readsAtCountdown = getResearch.mock.calls.length;
    await tick(55_000);
    expect(getResearch).toHaveBeenCalledTimes(readsAtCountdown); // nothing read while counting down

    freshWallet(client);
    server = overview({ items: overview().items.map((i) => (i.researchId === "GEN-BANK-1" ? { ...i, status: "DONE" as const } : i)) });
    const overviewReads = getOverview.mock.calls.length;
    await tick(5000); // past completesAt: the completion poll every 2 s
    await tick(2000);
    await tick(2000);
    expect(data()?.items[0]!.status).toBe("DONE");
    expect(data()?.active).toBeNull();
    expect(getOverview.mock.calls.length).toBeGreaterThan(overviewReads); // the tree is re-read (unlocks)
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
    const total = getResearch.mock.calls.length;
    await tick(30_000);
    expect(getResearch).toHaveBeenCalledTimes(total); // the stop condition
  });

  it("stops polling the payment when a rejected debit puts the research back to AVAILABLE", async () => {
    vi.spyOn(api, "getResearchOverview")
      .mockResolvedValueOnce(overview({ active: { researchId: "GEN-BANK-1", status: "PAYMENT_PENDING", completesAt: null } }))
      .mockResolvedValue(overview());
    const getResearch = vi.spyOn(api, "getResearch").mockResolvedValue(item({ status: "AVAILABLE" }));
    const { result } = renderHookWithClient(() => useResearch(polls));
    await tick();
    await tick(1000);
    expect(getResearch).toHaveBeenCalledOnce();
    await tick(10_000);
    expect(getResearch).toHaveBeenCalledOnce();
    expect(result.current.overview.status === "ready" && result.current.overview.data.active).toBeNull();
  });

  it("gives up on a slow payment ('still processing') and Check again polls once more", async () => {
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview({ active: { researchId: "GEN-BANK-1", status: "PAYMENT_PENDING", completesAt: null } }));
    const getResearch = vi.spyOn(api, "getResearch").mockResolvedValue(item({ status: "PAYMENT_PENDING" }));
    const { result } = renderHookWithClient(() => useResearch(polls));
    await tick();
    await tick(6000);
    expect(result.current.slow).toBe(true);
    const reads = getResearch.mock.calls.length;
    act(() => result.current.recheck());
    await tick(1000);
    expect(getResearch.mock.calls.length).toBe(reads + 1);
    expect(result.current.slow).toBe(false);
  });

  it("returns research.busy as an error and re-reads the tree", async () => {
    const getOverview = vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    vi.spyOn(api, "startResearch").mockRejectedValue(new ApiError(409, "research.busy", "busy"));
    const { result } = renderHookWithClient(() => useResearch(polls));
    await tick();
    let error: ApiError | null = null;
    await act(async () => {
      error = await result.current.start("GEN-BANK-1");
    });
    expect(error!.code).toBe("research.busy");
    await tick();
    expect(getOverview).toHaveBeenCalledTimes(2);
  });

  it("applyRead keeps active in step with the read", () => {
    const o = overview({ active: { researchId: "GEN-BANK-1", status: "PAYMENT_PENDING", completesAt: null } });
    expect(applyRead(o, item({ status: "IN_PROGRESS", completesAt: "z" })).active).toEqual({ researchId: "GEN-BANK-1", status: "IN_PROGRESS", completesAt: "z" });
    expect(applyRead(o, item({ status: "DONE" })).active).toBeNull();
  });
});

describe("useLab: conversion and its poll", () => {
  it("converts, polls until COMPLETED, then stops, invalidating the wallet and the terms", async () => {
    const getLab = vi.spyOn(api, "getLab").mockResolvedValue(lab());
    vi.spyOn(api, "convertResearchPoints").mockResolvedValue({ conversionId: "c-1", status: "PAYMENT_PENDING", rp: 200_000, expectedCash: 150_000 });
    const getConversion = vi
      .spyOn(api, "getLabConversion")
      .mockResolvedValueOnce(conversion({ status: "PAYMENT_PENDING", cash: null }))
      .mockResolvedValue(conversion());
    const { result, client } = renderHookWithClient(() => useLab({ intervalMs: 1000, timeoutMs: 5000 }));
    await tick();
    freshWallet(client);
    await act(async () => void (await result.current.convert(200_000)));
    expect(result.current.conversion).toMatchObject({ expectedCash: 150_000, conversion: { status: "PAYMENT_PENDING" } });
    expect(result.current.state.status === "ready" && result.current.state.lab.convertedToday).toBe(true);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);

    freshWallet(client);
    await tick(1000);
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(false);
    await tick(1000);
    expect(result.current.conversion?.conversion).toEqual(conversion());
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    expect(getLab.mock.calls.length).toBeGreaterThanOrEqual(2);
    await tick(10_000);
    expect(getConversion).toHaveBeenCalledTimes(2);
  });

  it("stops at CANCELLED", async () => {
    vi.spyOn(api, "getLab").mockResolvedValue(lab());
    vi.spyOn(api, "convertResearchPoints").mockResolvedValue({ conversionId: "c-1", status: "PAYMENT_PENDING", rp: 200_000, expectedCash: 150_000 });
    const getConversion = vi.spyOn(api, "getLabConversion").mockResolvedValue(conversion({ status: "CANCELLED", cash: null, cancelReason: "wallet.insufficient_funds" }));
    const { result } = renderHookWithClient(() => useLab({ intervalMs: 1000, timeoutMs: 5000 }));
    await tick();
    await act(async () => void (await result.current.convert(200_000)));
    await tick(1000);
    expect(result.current.conversion?.conversion.status).toBe("CANCELLED");
    await tick(10_000);
    expect(getConversion).toHaveBeenCalledOnce();
  });

  it("maps research.lab_limit and re-reads the terms", async () => {
    const getLab = vi.spyOn(api, "getLab").mockResolvedValue(lab());
    vi.spyOn(api, "convertResearchPoints").mockRejectedValue(new ApiError(409, "research.lab_limit", "limit"));
    const { result } = renderHookWithClient(() => useLab());
    await tick();
    let error: ApiError | null = null;
    await act(async () => {
      error = await result.current.convert(200_000);
    });
    expect(error!.code).toBe("research.lab_limit");
    await tick();
    expect(getLab).toHaveBeenCalledTimes(2);
    expect(researchKeys.lab.terms()).toEqual(["research", "lab", "terms"]);
  });
});
