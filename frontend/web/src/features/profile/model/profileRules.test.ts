import { describe, expect, it } from "vitest";
import { avatarUrlForRequest, validateAvatarUrl, validateDisplayName } from "./profileRules";

describe("validateDisplayName (mirrors DisplayName)", () => {
  it.each([
    ["", "Display name is required"],
    ["   ", "Display name is required"],
    [" pilot", "Display name must not start or end with whitespace"],
    ["pilot\t", "Display name must not start or end with whitespace"],
    ["ab", "Display name must be between 3 and 50 characters"],
    ["x".repeat(51), "Display name must be between 3 and 50 characters"]
  ])("rejects %j", (value, message) => {
    expect(validateDisplayName(value)).toBe(message);
  });

  it.each(["abc", "Sky Captain", "x".repeat(50), " ab"])("accepts %j", (value) => {
    // U+00A0 is not whitespace for Java's strip(), so the server accepts it too.
    expect(validateDisplayName(value)).toBeNull();
  });
});

describe("validateAvatarUrl (mirrors AvatarUrl; empty means no avatar)", () => {
  it.each(["", "https://img.example/a.png", "HTTPS://img.example/a.png", "https://img.example:8443/p?q=1"])("accepts %j", (value) => {
    expect(validateAvatarUrl(value)).toBeNull();
  });

  it.each([
    ["  ", "Avatar URL must not be blank"],
    ["http://img.example/a.png", "Avatar URL must be an absolute https URL"],
    ["img.example/a.png", "Avatar URL must be an absolute https URL"],
    ["https:///a.png", "Avatar URL must be an absolute https URL"],
    ["https://img.example/a b.png", "Avatar URL must be an absolute https URL"],
    ["https://img.example/" + "a".repeat(481), "Avatar URL must be at most 500 characters"]
  ])("rejects %j", (value, message) => {
    expect(validateAvatarUrl(value)).toBe(message);
  });

  it("sends an empty field as null", () => {
    expect(avatarUrlForRequest("")).toBeNull();
    expect(avatarUrlForRequest("https://a.example/x")).toBe("https://a.example/x");
  });
});
