import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "./ApiError";
import { configureHttpClient, request } from "./httpClient";

function respond(status: number, body: unknown) {
  return vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

afterEach(() => vi.unstubAllGlobals());

describe("httpClient", () => {
  it("sends the bearer token and parses JSON", async () => {
    const fetchMock = respond(200, { ok: true });
    vi.stubGlobal("fetch", fetchMock);
    configureHttpClient({ token: () => "abc", onUnauthorized: () => {} });

    await expect(request("GET", "/home/me")).resolves.toEqual({ ok: true });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/home/me");
    expect(init.headers.Authorization).toBe("Bearer abc");
  });

  it("maps a ProblemDetail to ApiError with its code", async () => {
    vi.stubGlobal("fetch", respond(404, { title: "Not Found", detail: "not ready", code: "home.not_ready" }));
    configureHttpClient({ token: () => "abc", onUnauthorized: () => {} });

    const error = await request("GET", "/home/me").catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 404, code: "home.not_ready", detail: "not ready" });
  });

  it("logs out on 401 when a token was sent", async () => {
    vi.stubGlobal("fetch", respond(401, {}));
    const onUnauthorized = vi.fn();
    configureHttpClient({ token: () => "expired", onUnauthorized });

    await expect(request("GET", "/home/me")).rejects.toMatchObject({ status: 401, code: "http.401" });
    expect(onUnauthorized).toHaveBeenCalledOnce();
  });

  it("does not log out on a failed login (no token)", async () => {
    vi.stubGlobal("fetch", respond(401, { code: "auth.invalid_credentials", detail: "Wrong" }));
    const onUnauthorized = vi.fn();
    configureHttpClient({ token: () => null, onUnauthorized });

    await expect(request("POST", "/auth/login", {})).rejects.toMatchObject({ code: "auth.invalid_credentials" });
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it("reports an unreachable server as network.unreachable", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(request("GET", "/home/me")).rejects.toMatchObject({ status: 0, code: "network.unreachable" });
  });
});
