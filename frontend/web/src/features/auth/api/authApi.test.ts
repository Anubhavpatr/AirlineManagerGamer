import { describe, expect, it } from "vitest";
import { AuthResponseSchema } from "./authApi";

/**
 * Invalid answers only. auth-service's real answer is parsed by this schema in the interactions
 * 'POST /api/auth/register' and 'POST /api/auth/login' (authApi.pact.test.ts, ADR 0034, P10-c).
 */
describe("AuthResponseSchema", () => {
  it("rejects an answer without a token", () => {
    expect(AuthResponseSchema.safeParse({ userId: "u-1", username: "pilot1", token: "" }).success).toBe(false);
    expect(AuthResponseSchema.safeParse({ userId: "u-1", username: "pilot1" }).success).toBe(false);
  });
});
