import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { NETWORK_ERRORS } from "../api/networkApi";
import { WORLD_ERRORS } from "../api/worldApi";
import { cancelReasonText, errorMessage } from "./messages";

const err = (code: string) => new ApiError(400, code, "raw server detail");

describe("network messages", () => {
  it.each([
    [NETWORK_ERRORS.hubRequired, "Routes start at one of your hubs. This airport is not an active hub of yours."],
    [NETWORK_ERRORS.tooClose, "These airports are less than 100 km apart. Pick a destination further away."],
    [NETWORK_ERRORS.hubExists, "You already have a hub at this airport."],
    [NETWORK_ERRORS.hubNotFound, "This hub is not one of yours any more."],
    [NETWORK_ERRORS.auditNotFound, "This audit could not be found."],
    [WORLD_ERRORS.continentNotFound, "This continent is not part of the game world."],
    [WORLD_ERRORS.countryNotFound, "This country is not part of the game world."]
  ])("words %s for the player", (code, message) => {
    expect(errorMessage(err(code))).toBe(message);
  });

  it("has a sentence for every network code, old and new", () => {
    for (const code of Object.values(NETWORK_ERRORS)) {
      expect(errorMessage(err(code))).not.toBe("raw server detail");
    }
  });

  it("falls back to the server's detail for unknown codes", () => {
    expect(errorMessage(err("network.something_new"))).toBe("raw server detail");
  });

  it("words a cancel reason for what was being paid", () => {
    expect(cancelReasonText("wallet.insufficient_funds")).toBe("Not enough cash to pay the opening cost.");
    expect(cancelReasonText("wallet.insufficient_funds", "hub")).toBe("Not enough cash to pay the hub price.");
    expect(cancelReasonText("wallet.insufficient_funds", "audit")).toBe("Not enough cash to pay the audit fee.");
    expect(cancelReasonText("network.payment_timeout", "audit")).toBe("The payment was not confirmed in time.");
    expect(cancelReasonText(null, "hub")).toBe("The request was cancelled.");
  });
});
