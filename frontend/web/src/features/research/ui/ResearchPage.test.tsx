import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as walletApi from "../../wallet/api/walletApi";
import * as api from "../api/researchApi";
import { conversion, item, lab, overview, walletSample } from "../testing/fixtures";
import { ResearchPage } from "./ResearchPage";

const fast = { intervalMs: 20, timeoutMs: 10_000 };

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <ResearchPage polls={{ payment: fast, completion: fast }} labPoll={fast} />
    </MemoryRouter>
  );
}

beforeEach(() => {
  vi.spyOn(walletApi, "getWallet").mockResolvedValue(walletSample);
  vi.spyOn(api, "getLab").mockResolvedValue(lab());
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("ResearchPage: tree", () => {
  it("shows the profile, then the tree by track and level with state, cost, duration, prerequisites by name and effects", async () => {
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    renderPage();
    const bank2 = await screen.findByTestId("research-GEN-BANK-2");
    expect(screen.getByText("3,000,000 R$")).toBeTruthy(); // R$ balance from the wallet
    expect(screen.getByText("200,000 R$ a game day")).toBeTruthy();
    expect(screen.getByRole("heading", { name: "General research" })).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Aircraft research" })).toBeTruthy();
    expect(screen.getByRole("list", { name: "General research, level 2" })).toBeTruthy();

    expect(within(bank2).getByText("Locked")).toBeTruthy();
    expect(within(bank2).getByText("1,500,000 R$ · 20 min")).toBeTruthy();
    expect(within(bank2).getByText("Needs Bank I first")).toBeTruthy();
    expect(within(bank2).getByText("Unlocks Northline Bank for loans")).toBeTruthy();
    expect(within(bank2).queryByRole("button")).toBeNull();

    const team = screen.getByTestId("research-GEN-TEAM-1");
    expect(within(team).getByText("Done")).toBeTruthy();
    expect(within(team).getByText("Audits 10 % cheaper in total")).toBeTruthy();
    expect(within(screen.getByTestId("research-AIR-AL-140")).getByText("Unlocks the AL-140 in the aircraft catalogue")).toBeTruthy();
  });

  it("shows the CARGO track as its own group and the STAFF items in the general track (round 13)", async () => {
    const cargoItem = { track: "CARGO", level: 1, status: "AVAILABLE" as const };
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(
      overview({
        items: [
          item({ researchId: "GEN-CARGO-1", kind: "CARGO", name: "Cargo option", status: "DONE", effects: [{ kind: "CARGO_UNLOCKED" }] }),
          item({ researchId: "GEN-STAFF-1", kind: "STAFF", name: "Staff I", effects: [{ kind: "HIRING_DISCOUNT_PERCENT", value: 20 }] }),
          item({ ...cargoItem, researchId: "CRG-KF-20", kind: "AIRCRAFT", name: "Kestrel 20F", prerequisites: ["GEN-CARGO-1"], effects: [{ kind: "AIRCRAFT_UNLOCK", ref: "KF-20" }] }),
          item({
            ...cargoItem,
            researchId: "CRG-SVC-COLD_CHAIN",
            kind: "SERVICE",
            name: "Cold chain",
            prerequisites: ["GEN-CARGO-1"],
            effects: [
              { kind: "CARGO_SERVICE_UNLOCK", ref: "COLD_CHAIN:BUDGET" },
              { kind: "CARGO_SERVICE_UNLOCK", ref: "COLD_CHAIN:PREMIUM" }
            ]
          })
        ]
      })
    );
    renderPage();
    const list = await screen.findByRole("list", { name: "Cargo research, level 1" });
    const coldChain = within(list).getByTestId("research-CRG-SVC-COLD_CHAIN");
    expect(within(coldChain).getByText("Unlocks the −2 setting of Cold chain")).toBeTruthy();
    expect(within(coldChain).getByText("Unlocks the +2 setting of Cold chain")).toBeTruthy();
    expect(within(coldChain).getByText("Needed Cargo option (done)")).toBeTruthy();
    expect(within(list).getByRole("button", { name: "Start Kestrel 20F" })).toBeTruthy();
    const general = screen.getByRole("list", { name: "General research, level 1" });
    expect(within(general).getByText("Hiring staff 20 % cheaper in total")).toBeTruthy();
  });

  it("disables Start with a reason when another research runs or the R$ do not suffice", async () => {
    vi.spyOn(walletApi, "getWallet").mockResolvedValue({ ...walletSample, researchPoints: 400_000 });
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    renderPage();
    const start = await screen.findByRole("button", { name: "Start Bank I" });
    await waitFor(() => expect((start as HTMLButtonElement).disabled).toBe(true));
    expect(start.getAttribute("aria-describedby")).toBeTruthy();
    expect(screen.getAllByText("Not enough research dollars: you have 400,000 R$.").length).toBeGreaterThan(0);
    expect(screen.queryByRole("button", { name: "Start Marketing teams I" })).toBeNull(); // DONE: no Start
  });

  it("starts through a confirm dialog, shows the payment, then the countdown", async () => {
    const completesAt = new Date(Date.now() + 5 * 60_000).toISOString();
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    const start = vi.spyOn(api, "startResearch").mockResolvedValue({ researchId: "GEN-LAB-1", requestId: "q", status: "PAYMENT_PENDING" });
    vi.spyOn(api, "getResearch").mockResolvedValue(item({ researchId: "GEN-LAB-1", name: "Laboratory I", status: "IN_PROGRESS", completesAt }));
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Start Laboratory I" }));
    const dialog = screen.getByRole("dialog", { name: "Start Laboratory I" });
    expect(within(dialog).getByText(/Pay 500,000 R\$ to start Laboratory I\? It takes 5 min/)).toBeTruthy();
    expect(within(dialog).getByText("Your balance: 3,000,000 R$, 2,500,000 R$ left after.")).toBeTruthy();
    expect(start).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Start for 500,000 R$" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(start).toHaveBeenCalledWith("GEN-LAB-1");
    const active = screen.getByTestId("active-research");
    expect(within(active).getByText("Laboratory I")).toBeTruthy();
    expect(await within(active).findByText(/^Completes in [45]:\d\d$/)).toBeTruthy();
    expect(within(active).getByRole("timer")).toBeTruthy();
  });

  it.each([
    ["research.busy", "Another research is already running. Wait until it is done to start the next one."],
    ["research.locked", "This research is locked: finish its prerequisites first."],
    ["research.already_done", "You have already finished this research."]
  ])("shows %s in plain words in the dialog", async (code, text) => {
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    vi.spyOn(api, "startResearch").mockRejectedValue(new ApiError(409, code, "raw"));
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Start Bank I" }));
    fireEvent.click(screen.getByRole("button", { name: "Start for 600,000 R$" }));
    expect((await screen.findByRole("alert")).textContent).toBe(text);
  });

  it("shows a load error with Try again", async () => {
    vi.spyOn(api, "getResearchOverview").mockRejectedValueOnce(new ApiError(503, "http.503", "Service unavailable")).mockResolvedValue(overview());
    renderPage();
    expect((await screen.findByRole("alert")).textContent).toBe("Service unavailable");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByTestId("research-GEN-BANK-1")).toBeTruthy();
  });
});

describe("ResearchPage: Lab", () => {
  it("shows today's terms and the expected cash as you type, converts and polls until COMPLETED", async () => {
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    vi.spyOn(api, "getLab").mockResolvedValueOnce(lab()).mockResolvedValue(lab({ convertedToday: true }));
    const convert = vi.spyOn(api, "convertResearchPoints").mockResolvedValue({ conversionId: "c-1", status: "PAYMENT_PENDING", rp: 200_000, expectedCash: 150_000 });
    vi.spyOn(api, "getLabConversion").mockResolvedValue(conversion());
    renderPage();
    expect(await screen.findByText("750 cash per 1,000 R$ (0.75 cash per R$)")).toBeTruthy();
    expect(screen.getByText("100,000 to 1,000,000 R$")).toBeTruthy();
    expect(screen.getByText("Not converted yet")).toBeTruthy();
    const input = screen.getByLabelText("Research dollars to convert");
    fireEvent.change(input, { target: { value: "50000" } });
    expect(screen.getByText("Convert at least 100,000 R$.")).toBeTruthy();
    fireEvent.change(input, { target: { value: "200001" } });
    expect(screen.getByText("You get 150,000 cash.")).toBeTruthy(); // floor(200,001 × 750 / 1000)
    fireEvent.change(input, { target: { value: "200000" } });
    fireEvent.click(screen.getByRole("button", { name: "Convert for 150,000 cash" }));
    await waitFor(() => expect(convert).toHaveBeenCalledWith(200_000));
    expect(await screen.findByText("Converted 200,000 R$ into 150,000 cash.")).toBeTruthy();
    expect(screen.getByText("Already converted (one conversion a game day)")).toBeTruthy();
  });

  it.each([
    ["research.lab_amount_out_of_range", 400, "This amount is outside today's Lab range. Check the minimum and maximum."],
    ["research.lab_limit", 409, "You already converted research dollars today. The Lab opens again tomorrow (game time)."]
  ])("maps %s", async (code, status, text) => {
    vi.spyOn(api, "getResearchOverview").mockResolvedValue(overview());
    vi.spyOn(api, "convertResearchPoints").mockRejectedValue(new ApiError(status, code, "raw"));
    renderPage();
    fireEvent.change(await screen.findByLabelText("Research dollars to convert"), { target: { value: "200000" } });
    fireEvent.click(screen.getByRole("button", { name: "Convert for 150,000 cash" }));
    expect((await screen.findByRole("alert")).textContent).toBe(text);
  });
});
