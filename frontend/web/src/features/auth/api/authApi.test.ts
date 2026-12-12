import { describe, expect, it } from "vitest";
import { AuthResponseSchema } from "./authApi";

describe("AuthResponseSchema", () => {
  it("accepts auth-service's answer", () => {
    const valid = { userId: "u-1", username: "pilot1", token: "jwt" };
    expect(AuthResponseSchema.parse(valid)).toEqual(valid);
  });

  it("rejects an answer without a token", () => {
    expect(AuthResponseSchema.safeParse({ userId: "u-1", username: "pilot1", token: "" }).success).toBe(false);
    expect(AuthResponseSchema.safeParse({ userId: "u-1", username: "pilot1" }).success).toBe(false);
  });
});
