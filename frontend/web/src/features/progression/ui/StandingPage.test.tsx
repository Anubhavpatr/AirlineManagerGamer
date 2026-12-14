import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import * as api from "../api/progressionApi";
import { emptyStanding, entry, points, rankingPage, standing } from "../testing/fixtures";
import { StandingPage } from "./StandingPage";

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <StandingPage />
    </MemoryRouter>
  );
}

beforeEach(() => {
  vi.spyOn(api, "getStanding").mockResolvedValue(standing());
  vi.spyOn(api, "getRanking").mockResolvedValue(rankingPage());
  vi.spyOn(api, "getCharacteristicPoints").mockResolvedValue(points());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("StandingPage: stars", () => {
  it("shows the stars badge, the average, the next threshold and the seven days (a missing day as missing)", async () => {
    renderPage();
    const badge = await screen.findByRole("img", { name: "Standing: 2 stars, Regional tier" });
    expect(badge.textContent).toContain("★ 2");
    expect(badge.textContent).toContain("Regional");
    expect(screen.getByText("21,000 cash per day")).toBeTruthy();
    expect(screen.getByTestId("next-threshold").textContent).toBe("3 stars at a 7-day average of 50,000 cash per day (29,000 to go).");
    expect(screen.getByTestId("standing-strip-2066-09-06").dataset.missing).toBe("true");
    expect(screen.getByTestId("standing-strip-2066-09-08").dataset.tone).toBe("loss");
    expect(screen.getByTestId("standing-day-2066-09-06").textContent).toContain("No result (counts 0)");
    expect(screen.getByTestId("standing-day-2066-09-08").textContent).toContain("−6,000");
    // the strip's text alternative names every day
    expect(screen.getByTestId("standing-strip").getAttribute("aria-label")).toContain("2066-09-06 no result");
  });

  it("before the first result: no stars yet, no strip, the first threshold", async () => {
    vi.spyOn(api, "getStanding").mockResolvedValue(emptyStanding);
    renderPage();
    expect(await screen.findByRole("img", { name: "Standing: no stars yet" })).toBeTruthy();
    expect(screen.queryByTestId("standing-strip")).toBeNull();
    expect(screen.getByText(/No game day result yet/)).toBeTruthy();
    expect(screen.getByTestId("next-threshold").textContent).toContain("1 star at a 7-day average of 5,000");
  });
});

describe("StandingPage: ranking", () => {
  it("lists the page with displayName only, highlights the own row on the page", async () => {
    renderPage();
    const own = await screen.findByTestId("rank-p-3");
    expect(own.dataset.own).toBe("true");
    expect(own.textContent).toContain("Airline 3");
    expect(own.textContent).toContain("(you)");
    expect(screen.getByTestId("rank-p-1").dataset.own).toBe("false");
    expect(screen.queryByTestId("ranking-pinned")).toBeNull();
    expect(screen.queryByText("p-1")).toBeNull(); // ids are never shown
    expect(screen.getByText("Page 1 of 3")).toBeTruthy();
  });

  it("pins the own row under the page when it is off the page", async () => {
    vi.spyOn(api, "getRanking").mockResolvedValue(rankingPage({ me: entry(77, { displayName: "My Air" }) }));
    renderPage();
    const pinned = await screen.findByTestId("ranking-pinned");
    const row = within(pinned).getByTestId("rank-p-77");
    expect(row.dataset.own).toBe("true");
    expect(row.textContent).toContain("77");
    expect(row.textContent).toContain("My Air");
  });

  it("pages through 50 at a time and the tier filter starts again at page 0", async () => {
    const get = vi.spyOn(api, "getRanking").mockImplementation(async (tier, page) => rankingPage({ page, players: tier === "GLOBAL" ? 3 : 120, entries: tier === "GLOBAL" ? [entry(1, { tier: "GLOBAL", stars: 8 })] : rankingPage().entries }));
    renderPage();
    await screen.findByText("Page 1 of 3");
    expect(get).toHaveBeenLastCalledWith(null, 0);
    expect((screen.getByRole("button", { name: "Previous page" }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.click(screen.getByRole("button", { name: "Next page" }));
    await screen.findByText("Page 2 of 3");
    expect(get).toHaveBeenLastCalledWith(null, 1);

    fireEvent.change(screen.getByLabelText("Tier"), { target: { value: "GLOBAL" } });
    await waitFor(() => expect(get).toHaveBeenLastCalledWith("GLOBAL", 0));
    await waitFor(() => expect(screen.queryByRole("navigation", { name: "Ranking pages" })).toBeNull()); // one page only
    expect(screen.getByLabelText("Tier")).toHaveProperty("value", "GLOBAL");

    fireEvent.change(screen.getByLabelText("Tier"), { target: { value: "ALL" } });
    await waitFor(() => expect(get).toHaveBeenLastCalledWith(null, 0));
  });

  it("before the first snapshot it says so", async () => {
    vi.spyOn(api, "getRanking").mockResolvedValue({ gameDay: null, players: 0, page: 0, pageSize: 50, entries: [], me: null });
    renderPage();
    expect(await screen.findByText(/The first ranking is drawn up/)).toBeTruthy();
  });

  it("maps progression.invalid_tier to words", async () => {
    vi.spyOn(api, "getRanking").mockRejectedValue(new ApiError(400, "progression.invalid_tier", "bad tier"));
    renderPage();
    expect(await screen.findByText("That tier does not exist.")).toBeTruthy();
  });
});

describe("StandingPage: research points", () => {
  it("shows the pool and each characteristic against the cap of 300", async () => {
    renderPage();
    expect((await screen.findByTestId("points-unallocated")).textContent).toBe("150");
    expect(screen.getByTestId("points-VALUE_FOR_MONEY").textContent).toContain("120 / 300");
    expect(screen.getByTestId("points-RELIABILITY").textContent).toContain("300 / 300");
    expect(screen.queryByTestId("points-SAFETY")).toBeNull();
    expect(screen.getByLabelText("Comfort: 0 of 300 points")).toBeTruthy();
  });

  it("allocates in steps of 10 only after a confirm that says it is final; invalidates characteristics and Home", async () => {
    const allocate = vi.spyOn(api, "allocatePoints").mockResolvedValue(points({ unallocated: 100, allocated: { ...points().allocated, COMFORT: 50 } }));
    const { client } = renderPage();
    const invalidate = vi.spyOn(client, "invalidateQueries");
    const input = (await screen.findByLabelText("Points to allocate")) as HTMLInputElement;
    expect(input.step).toBe("10");
    fireEvent.change(screen.getByLabelText("Characteristic"), { target: { value: "COMFORT" } });

    fireEvent.change(input, { target: { value: "55" } });
    expect(screen.getByText("Points go in steps of 10.")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Allocate…" }));
    expect(screen.queryByRole("dialog")).toBeNull();

    fireEvent.change(input, { target: { value: "50" } });
    fireEvent.click(screen.getByRole("button", { name: "Allocate…" }));
    const dialog = screen.getByRole("dialog", { name: "Allocate research points" });
    expect(dialog.textContent).toContain("This is final: allocated points cannot be taken back.");
    expect(dialog.textContent).toContain("Comfort");
    expect(allocate).not.toHaveBeenCalled();

    fireEvent.click(within(dialog).getByRole("button", { name: "Allocate 50 points" }));
    await waitFor(() => expect(allocate).toHaveBeenCalledWith({ characteristic: "COMFORT", points: 50 }));
    await waitFor(() => expect(screen.getByTestId("points-unallocated").textContent).toBe("100"));
    expect(screen.getByTestId("points-COMFORT").textContent).toContain("50 / 300");
    expect(screen.queryByRole("dialog")).toBeNull();
    const keys = invalidate.mock.calls.map((c) => JSON.stringify(c[0]?.queryKey));
    expect(keys).toContain(JSON.stringify(operationsKeys.characteristics()));
    expect(keys).toContain(JSON.stringify(homeKeys.all));
  });

  it("cancel closes the dialog without allocating", async () => {
    const allocate = vi.spyOn(api, "allocatePoints");
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Allocate…" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(allocate).not.toHaveBeenCalled();
  });

  it("refuses more than the pool or the cap on the client", async () => {
    renderPage();
    const input = await screen.findByLabelText("Points to allocate");
    fireEvent.change(input, { target: { value: "200" } });
    expect(screen.getByText("You have 150 unallocated points.")).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Characteristic"), { target: { value: "RELIABILITY" } });
    expect((screen.getByRole("button", { name: "Allocate…" }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText("This characteristic has reached its cap.")).toBeTruthy();
  });

  it.each([
    ["progression.points_unavailable", 409, "You do not have that many unallocated research points."],
    ["progression.characteristic_cap", 409, "That would take this characteristic above its cap of 300 research points."],
    ["progression.invalid_points", 400, "Points go in steps of 10, and at least 10."],
    ["progression.invalid_characteristic", 400, "Research points cannot go to this characteristic."]
  ])("maps %s to words", async (code, status, message) => {
    vi.spyOn(api, "allocatePoints").mockRejectedValue(new ApiError(status, code, "server words"));
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Allocate…" }));
    fireEvent.click(screen.getByRole("button", { name: "Allocate 10 points" }));
    expect((await screen.findByRole("alert")).textContent).toBe(message);
  });
});
