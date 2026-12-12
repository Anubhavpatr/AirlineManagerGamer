import { describe, expect, it } from "vitest";
import { ApiContractError, ApiError } from "../api/ApiError";
import { createQueryClient, MAX_RETRIES, retryDelay, shouldRetry } from "./queryClient";

describe("shouldRetry", () => {
  it("never retries a 4xx: it is the server's answer", () => {
    expect(shouldRetry(0, new ApiError(404, "player.not_found", "x"))).toBe(false);
    expect(shouldRetry(0, new ApiError(409, "network.route_exists", "x"))).toBe(false);
  });

  it(`retries network errors and 5xx up to ${MAX_RETRIES} times`, () => {
    for (const error of [new ApiError(0, "network.unreachable", "x"), new ApiError(503, "http.503", "x")]) {
      expect(shouldRetry(0, error)).toBe(true);
      expect(shouldRetry(1, error)).toBe(true);
      expect(shouldRetry(2, error)).toBe(false);
    }
  });

  it("never retries a contract mismatch or a non-API error", () => {
    expect(shouldRetry(0, new ApiContractError(200, "GET /x", "bad"))).toBe(false);
    expect(shouldRetry(0, new TypeError("bug"))).toBe(false);
  });
});

describe("retryDelay", () => {
  it("backs off exponentially, capped", () => {
    expect([0, 1, 2, 3, 4].map(retryDelay)).toEqual([1000, 2000, 4000, 8000, 8000]);
  });
});

describe("createQueryClient", () => {
  it("uses the retry rule, no window-focus refetch, and never retries mutations", () => {
    const defaults = createQueryClient().getDefaultOptions();
    expect(defaults.queries?.retry).toBe(shouldRetry);
    expect(defaults.queries?.refetchOnWindowFocus).toBe(false);
    expect(defaults.mutations?.retry).toBe(false);
  });

  it("can switch retries off (tests)", () => {
    expect(createQueryClient({ retry: false }).getDefaultOptions().queries?.retry).toBe(false);
  });
});
