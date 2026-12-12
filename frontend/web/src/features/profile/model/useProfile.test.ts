import { afterEach, describe, expect, it, vi } from "vitest";
import { act, waitFor } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import * as profileApi from "../api/profileApi";
import { PlayerProfile } from "../api/profileApi";
import { profileKeys } from "./queryKeys";
import { useProfile } from "./useProfile";

const profile: PlayerProfile = { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1, createdAt: "2026-12-11T10:00:00Z" };
const notFound = () => new ApiError(404, "player.not_found", "No player exists for id p");
const fast = { attempts: 3, delayMs: 0 };

afterEach(() => vi.restoreAllMocks());

describe("useProfile", () => {
  it("loads the profile", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const { result } = renderHookWithClient(() => useProfile(fast));

    expect(result.current.state.status).toBe("loading");
    await waitFor(() => expect(result.current.state).toEqual({ status: "ready", profile }));
  });

  it("retries while the player is not created yet", async () => {
    const get = vi.spyOn(profileApi, "getMyProfile").mockRejectedValueOnce(notFound()).mockResolvedValue(profile);
    const { result } = renderHookWithClient(() => useProfile(fast));

    await waitFor(() => expect(result.current.state.status).toBe("ready"));
    expect(get).toHaveBeenCalledTimes(2);
  });

  it("gives up after the attempts and does not retry other errors", async () => {
    const get = vi.spyOn(profileApi, "getMyProfile").mockRejectedValue(notFound());
    const { result } = renderHookWithClient(() => useProfile(fast));
    await waitFor(() => expect(result.current.state.status).toBe("error"));
    expect(get).toHaveBeenCalledTimes(3);

    get.mockReset().mockRejectedValue(new ApiError(500, "http.500", "Server exploded"));
    act(() => result.current.reload());
    await waitFor(() => expect(result.current.state).toEqual({ status: "error", message: "Server exploded" }));
    expect(get).toHaveBeenCalledOnce();
  });

  it("saves and returns the server's copy", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const saved = { ...profile, displayName: "Sky Captain" };
    const update = vi.spyOn(profileApi, "updateMyProfile").mockResolvedValue(saved);
    const { result } = renderHookWithClient(() => useProfile(fast));
    await waitFor(() => expect(result.current.state.status).toBe("ready"));

    let returned: PlayerProfile | null = null;
    await act(async () => {
      returned = await result.current.save({ displayName: "Sky Captain", avatarUrl: null });
    });

    expect(update).toHaveBeenCalledWith({ displayName: "Sky Captain", avatarUrl: null });
    expect(returned).toEqual(saved);
    expect(result.current.state).toEqual({ status: "ready", profile: saved });
    expect(result.current.saving).toBe(false);
    expect(result.current.saveError).toBeNull();
  });

  it("keeps the server's rejection as saveError and resolves to null", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const rejection = new ApiError(400, "player.invalid_display_name", "Display name must be between 3 and 50 characters");
    vi.spyOn(profileApi, "updateMyProfile").mockRejectedValue(rejection);
    const { result } = renderHookWithClient(() => useProfile(fast));
    await waitFor(() => expect(result.current.state.status).toBe("ready"));

    let returned: PlayerProfile | null = profile;
    await act(async () => {
      returned = await result.current.save({ displayName: "ok?", avatarUrl: null });
    });

    expect(returned).toBeNull();
    expect(result.current.saveError).toBe(rejection);
    expect(result.current.state).toEqual({ status: "ready", profile });
  });

  it("puts the saved profile in the cache and invalidates the Home dashboard", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const saved = { ...profile, displayName: "Sky Captain" };
    vi.spyOn(profileApi, "updateMyProfile").mockResolvedValue(saved);
    const { result, client } = renderHookWithClient(() => useProfile(fast));
    client.setQueryData(homeKeys.dashboard(), { stale: "dashboard" });
    await waitFor(() => expect(result.current.state.status).toBe("ready"));

    await act(async () => {
      await result.current.save({ displayName: "Sky Captain", avatarUrl: null });
    });

    expect(client.getQueryData(profileKeys.me())).toEqual(saved);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
  });

  it("shows a contract mismatch as the generic message", async () => {
    const { ApiContractError } = await import("../../../shared/api/ApiError");
    vi.spyOn(profileApi, "getMyProfile").mockRejectedValue(new ApiContractError(200, "GET /players/me", "rank: expected number"));
    const { result } = renderHookWithClient(() => useProfile(fast));
    await waitFor(() => expect(result.current.state).toEqual({ status: "error", message: "The server sent an unexpected response. Please try again later." }));
  });
});
