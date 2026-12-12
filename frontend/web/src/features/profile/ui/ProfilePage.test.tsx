import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as profileApi from "../api/profileApi";
import { PlayerProfile } from "../api/profileApi";
import { ProfilePage } from "./ProfilePage";

const profile: PlayerProfile = { id: "p", displayName: "pilot1", avatarUrl: null, rank: 3, createdAt: "2026-12-11T10:00:00Z" };

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

function renderPage(onSaved = vi.fn(), onCancel = vi.fn()) {
  renderWithClient(
    <MemoryRouter>
      <ProfilePage onSaved={onSaved} onCancel={onCancel} loadOptions={{ attempts: 1, delayMs: 0 }} />
    </MemoryRouter>
  );
  return { onSaved, onCancel };
}

const nameInput = () => screen.getByLabelText("Display name") as HTMLInputElement;
const avatarInput = () => screen.getByLabelText("Avatar URL") as HTMLInputElement;
const saveButton = () => screen.getByRole("button", { name: "Save" }) as HTMLButtonElement;
const type = (input: HTMLInputElement, value: string) => fireEvent.change(input, { target: { value } });

describe("ProfilePage", () => {
  it("shows the loaded profile with labelled fields, read-only rank stars and a way back home", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    renderPage();

    expect(screen.getByRole("status").textContent).toContain("Loading");
    expect((await screen.findByLabelText("Display name")) as HTMLInputElement).toHaveProperty("value", "pilot1");
    expect(avatarInput().value).toBe("");
    expect(screen.getByRole("img", { name: "Rank 3" })).toBeTruthy();
    expect(screen.getByRole("link", { name: /Back to Home/ }).getAttribute("href")).toBe("/");
    expect(saveButton().disabled).toBe(true); // nothing changed yet
  });

  it("shows the backend's validation message before sending, and sends nothing", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const update = vi.spyOn(profileApi, "updateMyProfile");
    renderPage();
    await screen.findByLabelText("Display name");

    type(nameInput(), "ab");
    type(avatarInput(), "http://img.example/a.png");
    fireEvent.click(saveButton());

    expect(screen.getByText("Display name must be between 3 and 50 characters")).toBeTruthy();
    expect(screen.getByText("Avatar URL must be an absolute https URL")).toBeTruthy();
    expect(nameInput().getAttribute("aria-invalid")).toBe("true");
    expect(nameInput().getAttribute("aria-describedby")).toContain("profile-display-name-error");
    expect(document.activeElement).toBe(nameInput());
    expect(update).not.toHaveBeenCalled();
  });

  it("validates a field once it loses focus", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    renderPage();
    await screen.findByLabelText("Display name");

    type(nameInput(), " pilot1");
    expect(screen.queryByText("Display name must not start or end with whitespace")).toBeNull();
    fireEvent.blur(nameInput());
    expect(screen.getByText("Display name must not start or end with whitespace")).toBeTruthy();
  });

  it("shows the server's message and error code next to the field it rejected", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    vi.spyOn(profileApi, "updateMyProfile").mockRejectedValue(
      new ApiError(400, "player.invalid_avatar_url", "Avatar URL must be an absolute https URL")
    );
    const { onSaved } = renderPage();
    await screen.findByLabelText("Display name");

    type(avatarInput(), "https://img.example/a.png");
    fireEvent.click(saveButton());

    const error = await screen.findByText("player.invalid_avatar_url");
    expect(error.closest("#profile-avatar-url-error")).not.toBeNull();
    expect(onSaved).not.toHaveBeenCalled();

    type(avatarInput(), "https://img.example/b.png"); // editing clears the stale server error
    expect(screen.queryByText("player.invalid_avatar_url")).toBeNull();
  });

  it("shows other server errors for the whole form", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    vi.spyOn(profileApi, "updateMyProfile").mockRejectedValue(new ApiError(0, "network.unreachable", "The server could not be reached."));
    renderPage();
    await screen.findByLabelText("Display name");

    type(nameInput(), "Sky Captain");
    fireEvent.click(saveButton());

    const alert = await screen.findByText(/The server could not be reached/);
    expect(alert.textContent).toContain("network.unreachable");
  });

  it("saves the full profile, shows the saving state, then reports the server's copy", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue({ ...profile, avatarUrl: "https://img.example/old.png" });
    let finish: (p: PlayerProfile) => void = () => {};
    const update = vi.spyOn(profileApi, "updateMyProfile").mockReturnValue(new Promise((resolve) => (finish = resolve)));
    const { onSaved } = renderPage();
    await screen.findByLabelText("Display name");
    expect((screen.getByAltText("Avatar preview") as HTMLImageElement).src).toBe("https://img.example/old.png");

    type(nameInput(), "Sky Captain");
    type(avatarInput(), ""); // remove the avatar
    fireEvent.click(saveButton());

    await waitFor(() => expect(update).toHaveBeenCalledWith({ displayName: "Sky Captain", avatarUrl: null }));
    expect(await screen.findByRole("button", { name: "Saving…" })).toHaveProperty("disabled", true);
    expect(nameInput().disabled).toBe(true);

    const saved = { ...profile, displayName: "Sky Captain" };
    finish(saved);
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(saved));
  });

  it("cancels without saving", async () => {
    vi.spyOn(profileApi, "getMyProfile").mockResolvedValue(profile);
    const update = vi.spyOn(profileApi, "updateMyProfile");
    const { onCancel } = renderPage();
    await screen.findByLabelText("Display name");

    type(nameInput(), "Sky Captain");
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(onCancel).toHaveBeenCalledOnce();
    expect(update).not.toHaveBeenCalled();
  });

  it("shows a load error with a retry", async () => {
    const get = vi.spyOn(profileApi, "getMyProfile").mockRejectedValueOnce(new ApiError(500, "http.500", "Request failed (500)"));
    get.mockResolvedValue(profile);
    renderPage();

    expect((await screen.findByRole("alert")).textContent).toBe("Request failed (500)");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByLabelText("Display name")).toBeTruthy();
  });
});
