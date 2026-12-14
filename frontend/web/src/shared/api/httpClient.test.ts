import { afterEach, describe, expect, it, vi } from "vitest";
import { z } from "zod";
import { ApiContractError, ApiError, UNEXPECTED_RESPONSE, UNEXPECTED_RESPONSE_MESSAGE } from "./ApiError";
import { configureHttpClient, httpDelete, httpGet, httpPost, httpPut } from "./httpClient";

function respond(status: number, body: unknown) {
  return vi.fn().mockImplementation(async () => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

const Ok = z.object({ ok: z.boolean() });

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("httpClient", () => {
  it("sends the bearer token and returns the parsed body", async () => {
    const fetchMock = respond(200, { ok: true, extra: "ignored" });
    vi.stubGlobal("fetch", fetchMock);
    configureHttpClient({ token: () => "abc", onUnauthorized: () => {} });

    await expect(httpGet("/home/me", Ok)).resolves.toEqual({ ok: true });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/home/me");
    expect(init.method).toBe("GET");
    expect(init.headers.Authorization).toBe("Bearer abc");
  });

  it("sends JSON bodies with POST and PUT", async () => {
    const fetchMock = respond(200, { ok: true });
    vi.stubGlobal("fetch", fetchMock);

    await httpPost("/x", { a: 1 }, Ok);
    await httpPut("/y", { b: 2 }, Ok);
    expect(fetchMock.mock.calls.map(([url, init]) => [url, init.method, JSON.parse(init.body), init.headers["Content-Type"]])).toEqual([
      ["/api/x", "POST", { a: 1 }, "application/json"],
      ["/api/y", "PUT", { b: 2 }, "application/json"]
    ]);
  });

  it("ignores the body of a DELETE", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 204 })));
    await expect(httpDelete("/network/routes/r-1")).resolves.toBeUndefined();
  });

  it("turns a body that fails the schema into ApiContractError and logs it", async () => {
    vi.stubGlobal("fetch", respond(200, { ok: "yes" }));
    const log = vi.spyOn(console, "error").mockImplementation(() => {});

    const error = await httpGet("/home/me", Ok).catch((e) => e);
    expect(error).toBeInstanceOf(ApiContractError);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 200, code: UNEXPECTED_RESPONSE, detail: UNEXPECTED_RESPONSE_MESSAGE, endpoint: "GET /home/me" });
    expect(log).toHaveBeenCalledOnce();
    expect(String(log.mock.calls[0]![0])).toContain("GET /home/me");
  });

  it("turns a body that is not JSON into ApiContractError", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("<html>", { status: 200 })));
    vi.spyOn(console, "error").mockImplementation(() => {});
    await expect(httpGet("/home/me", Ok)).rejects.toBeInstanceOf(ApiContractError);
  });

  it("maps a ProblemDetail to ApiError with its code", async () => {
    vi.stubGlobal("fetch", respond(404, { title: "Not Found", detail: "not ready", code: "home.not_ready" }));
    configureHttpClient({ token: () => "abc", onUnauthorized: () => {} });

    const error = await httpGet("/home/me", Ok).catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).not.toBeInstanceOf(ApiContractError);
    expect(error).toMatchObject({ status: 404, code: "home.not_ready", detail: "not ready" });
  });

  it("keeps the ProblemDetail's other members as properties (round 9)", async () => {
    vi.stubGlobal("fetch", respond(409, { title: "Conflict", detail: "cooldown", code: "operations.spending_change_cooldown", changeableAt: "2066-09-13T00:00:00Z" }));
    configureHttpClient({ token: () => "abc", onUnauthorized: () => {} });

    const error = (await httpPut("/operations/spending", { level: 1 }, Ok).catch((e) => e)) as ApiError;
    expect(error.code).toBe("operations.spending_change_cooldown");
    expect(error.properties.changeableAt).toBe("2066-09-13T00:00:00Z");
  });

  it("gives an empty property set when the error body is not an object", async () => {
    vi.stubGlobal("fetch", respond(500, null));
    configureHttpClient({ token: () => "abc", onUnauthorized: () => {} });

    const error = (await httpGet("/x", Ok).catch((e) => e)) as ApiError;
    expect(error).toMatchObject({ status: 500, code: "http.500" });
    expect(error.properties).toEqual({});
  });

  it("logs out on 401 when a token was sent", async () => {
    vi.stubGlobal("fetch", respond(401, {}));
    const onUnauthorized = vi.fn();
    configureHttpClient({ token: () => "expired", onUnauthorized });

    await expect(httpGet("/home/me", Ok)).rejects.toMatchObject({ status: 401, code: "http.401" });
    expect(onUnauthorized).toHaveBeenCalledOnce();
  });

  it("does not log out on a failed login (no token)", async () => {
    vi.stubGlobal("fetch", respond(401, { code: "auth.invalid_credentials", detail: "Wrong" }));
    const onUnauthorized = vi.fn();
    configureHttpClient({ token: () => null, onUnauthorized });

    await expect(httpPost("/auth/login", {}, Ok)).rejects.toMatchObject({ code: "auth.invalid_credentials" });
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it("reports an unreachable server as network.unreachable", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(httpGet("/home/me", Ok)).rejects.toMatchObject({ status: 0, code: "network.unreachable" });
  });
});
