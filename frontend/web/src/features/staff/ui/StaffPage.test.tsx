import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import { walletKeys } from "../../wallet/model/queryKeys";
import * as api from "../api/staffApi";
import { staffKeys } from "../model/queryKeys";
import { emptyStaff, hiring, staff } from "../testing/fixtures";
import { StaffPage } from "./StaffPage";

function renderPage(timeoutMs = 10_000) {
  return renderWithClient(
    <MemoryRouter>
      <StaffPage pollOptions={{ intervalMs: 20, timeoutMs }} />
    </MemoryRouter>
  );
}

const counts = () => screen.getByTestId("staff-counts");
const fact = (label: string) => within(counts()).getByText(label).nextElementSibling?.textContent;

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("StaffPage: workforce", () => {
  it("shows jobs by asset kind, the counts, the payroll and the saving if all were permanent", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff({ jobs: 40, agencyWorkers: 30, permanentWorkers: 12, idleWorkers: 2, dailyPayroll: 30 * 120 + 12 * 60 }));
    renderPage();
    await screen.findByTestId("staff-counts");
    expect(fact("Jobs")).toBe("40");
    expect(fact("Agency workers")).toBe("30");
    expect(fact("Permanent staff")).toBe("12");
    expect(fact("Idle staff")).toBe("2");
    expect(fact("Daily payroll")).toBe("4,320 cash");
    const payroll = screen.getByTestId("staff-payroll").textContent;
    expect(payroll).toContain("Agency workers cost 83 % of the payroll.");
    expect(payroll).toContain("Saved per day if all were permanent: 1,800 cash");
    const byAsset = screen.getByTestId("staff-by-asset");
    expect(within(byAsset).getByRole("row", { name: "Hubs 25" })).toBeTruthy();
    expect(within(byAsset).getByRole("row", { name: "Routes 7" })).toBeTruthy();
    expect(within(byAsset).getByRole("row", { name: "Aircraft 8" })).toBeTruthy();
  });

  it("shows a helpful empty state before the first asset, without the controls", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(emptyStaff());
    renderPage();
    const empty = await screen.findByTestId("staff-empty");
    expect(empty.textContent).toContain("No staff yet");
    expect(within(empty).getByRole("link", { name: "hub" }).getAttribute("href")).toBe("/hubs");
    expect(screen.queryByRole("form", { name: "Hire agency workers" })).toBeNull();
    expect(screen.queryByRole("form", { name: "Retire idle staff" })).toBeNull();
  });

  it("renders without wages and byAsset (tolerant parsing)", async () => {
    const { wages: _w, byAsset: _b, ...bare } = staff();
    vi.spyOn(api, "getStaff").mockResolvedValue(bare);
    renderPage();
    await screen.findByTestId("staff-counts");
    expect(screen.queryByTestId("staff-by-asset")).toBeNull();
    expect(screen.getByTestId("hire-hint").textContent).toBe("The cost is shown once the wages are known.");
  });

  it("shows a load error with Try again", async () => {
    vi.spyOn(api, "getStaff").mockRejectedValueOnce(new ApiError(503, "http.503", "Service unavailable")).mockResolvedValue(staff());
    renderPage();
    expect((await screen.findByRole("alert")).textContent).toBe("Service unavailable");
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByTestId("staff-counts")).toBeTruthy();
  });
});

async function hireTen() {
  const form = await screen.findByRole("form", { name: "Hire agency workers" });
  const input = within(form).getByLabelText("Agency workers to hire permanently");
  fireEvent.change(input, { target: { value: "41" } });
  expect(within(form).getByTestId("hire-hint").textContent).toBe("You have 40 agency workers.");
  expect((within(form).getByRole("button", { name: "Hire…" }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.change(within(form).getByLabelText("Agency workers to hire, slider"), { target: { value: "10" } });
  expect((input as HTMLInputElement).value).toBe("10");
  expect(within(form).getByTestId("hire-hint").textContent).toBe("One-off cost: 3,000 cash. Saves 600 cash per game day.");
  fireEvent.click(within(form).getByRole("button", { name: "Hire…" }));
  const dialog = screen.getByRole("dialog", { name: "Hire agency workers permanently" });
  expect(dialog.textContent).toContain("Hire 10 agency workers as permanent staff for 3,000 cash?");
  fireEvent.click(within(dialog).getByRole("button", { name: "Confirm hiring" }));
}

describe("StaffPage: hiring polled until it settles", () => {
  it.each([
    ["HIRED", "10 workers hired: they are now permanent staff.", "status"],
    ["REJECTED", "The hiring of 10 workers was refused: not enough cash for 3,000. Nothing changed.", "alert"],
    ["TIMED_OUT", "The payment for 10 workers took too long and was cancelled. Nothing changed; any late payment is refunded.", "alert"]
  ] as const)("%s: confirms, polls GET /hiring/{id}, shows the outcome, then stops and invalidates staff, Home and wallet", async (status, text, role) => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff());
    const hire = vi.spyOn(api, "hireStaff").mockResolvedValue(hiring());
    const get = vi.spyOn(api, "getHiring").mockResolvedValueOnce(hiring()).mockResolvedValue(hiring({ status }));
    const { client } = renderPage();
    await hireTen();
    expect(hire).toHaveBeenCalledWith(10);
    const box = await screen.findByTestId("hiring-status");
    expect(box.textContent).toContain("Paying 3,000 cash to hire 10 workers…");
    client.setQueryData(walletKeys.me(), { cash: 1 });
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    await waitFor(() => expect(within(screen.getByTestId("hiring-status")).getByRole(role).textContent).toContain(text));
    expect(get).toHaveBeenCalledWith("h-1");
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    const reads = get.mock.calls.length;
    await new Promise((r) => setTimeout(r, 120));
    expect(get.mock.calls.length).toBe(reads); // the stop condition
  });

  it("locks the form while the hiring is pending", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff());
    vi.spyOn(api, "hireStaff").mockResolvedValue(hiring());
    vi.spyOn(api, "getHiring").mockResolvedValue(hiring());
    renderPage();
    await hireTen();
    await screen.findByTestId("hiring-status");
    await waitFor(() => expect((screen.getByRole("button", { name: "Hire…" }) as HTMLButtonElement).disabled).toBe(true));
    expect(screen.getByTestId("hire-hint").textContent).toMatch(/already being paid/);
  });

  it("follows a hiring found pending on reload (pendingHiring)", async () => {
    vi.spyOn(api, "getStaff")
      .mockResolvedValueOnce(staff({ pendingHiring: { requestId: "h-7", workers: 5, cost: 1_500 } }))
      .mockResolvedValue(staff({ agencyWorkers: 35, permanentWorkers: 5 }));
    const get = vi.spyOn(api, "getHiring").mockResolvedValueOnce(hiring({ requestId: "h-7", workers: 5, cost: 1_500 })).mockResolvedValue(hiring({ requestId: "h-7", workers: 5, cost: 1_500, status: "HIRED" }));
    renderPage();
    expect((await screen.findByTestId("hiring-status")).textContent).toContain("Paying 1,500 cash to hire 5 workers…");
    await waitFor(() => expect(screen.getByTestId("hiring-status").textContent).toContain("5 workers hired"));
    expect(get).toHaveBeenCalledWith("h-7");
    await waitFor(() => expect(fact("Permanent staff")).toBe("5")); // the read model is re-read
  });

  it("says when the payment takes longer than the poll, and checks again on demand", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff({ pendingHiring: { requestId: "h-1", workers: 10, cost: 3_000 } }));
    const get = vi.spyOn(api, "getHiring").mockResolvedValue(hiring());
    renderPage(100);
    expect(await screen.findByText(/Still processing/, {}, { timeout: 2000 })).toBeTruthy();
    get.mockResolvedValue(hiring({ status: "HIRED" }));
    fireEvent.click(screen.getByRole("button", { name: "Check again" }));
    await waitFor(() => expect(screen.getByTestId("hiring-status").textContent).toContain("10 workers hired"));
  });

  it.each([
    ["staff.not_enough_agency_workers", 409, "You do not have that many agency workers any more. The numbers have been refreshed."],
    ["staff.hiring_pending", 409, "A hiring is already being paid. Wait until it has settled, then try again."],
    ["staff.invalid_workers", 400, "Enter a whole number of workers, at least 1."]
  ])("maps %s to words", async (code, statusCode, words) => {
    const get = vi.spyOn(api, "getStaff").mockResolvedValue(staff());
    vi.spyOn(api, "hireStaff").mockRejectedValue(new ApiError(statusCode, code, "raw"));
    renderPage();
    await hireTen();
    expect((await screen.findByRole("alert")).textContent).toBe(words);
    if (statusCode === 409) await waitFor(() => expect(get).toHaveBeenCalledTimes(2)); // stale numbers re-read
  });
});

describe("StaffPage: retirement", () => {
  it("is disabled at 0 idle, with the reason", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff({ idleWorkers: 0 }));
    renderPage();
    const form = await screen.findByRole("form", { name: "Retire idle staff" });
    expect((within(form).getByRole("button", { name: "Retire" }) as HTMLButtonElement).disabled).toBe(true);
    expect((within(form).getByLabelText("Idle workers to retire") as HTMLInputElement).disabled).toBe(true);
    expect(within(form).getByTestId("retire-hint").textContent).toMatch(/No staff are idle/);
  });

  it("retires 1..idle (200 writes the read model) and invalidates Home", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff({ jobs: 30, agencyWorkers: 0, permanentWorkers: 33, idleWorkers: 3, dailyPayroll: 1_980 }));
    const retire = vi.spyOn(api, "retireStaff").mockResolvedValue(staff({ jobs: 30, agencyWorkers: 0, permanentWorkers: 31, idleWorkers: 1, dailyPayroll: 1_860 }));
    const { client } = renderPage();
    const form = await screen.findByRole("form", { name: "Retire idle staff" });
    const input = within(form).getByLabelText("Idle workers to retire");
    fireEvent.change(input, { target: { value: "4" } });
    expect(within(form).getByTestId("retire-hint").textContent).toBe("You have 3 idle workers.");
    expect((within(form).getByRole("button", { name: "Retire" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.change(input, { target: { value: "0" } });
    expect(within(form).getByTestId("retire-hint").textContent).toBe("Retire at least 1 worker.");
    fireEvent.change(input, { target: { value: "2" } });
    expect(within(form).getByTestId("retire-hint").textContent).toBe("Saves 120 cash per game day. Retiring is free.");
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    fireEvent.click(within(form).getByRole("button", { name: "Retire" }));
    expect((await screen.findByRole("status")).textContent).toBe("2 idle workers retired.");
    expect(retire).toHaveBeenCalledWith(2);
    expect(fact("Idle staff")).toBe("1");
    expect(client.getQueryData<api.Staff>(staffKeys.overview())?.permanentWorkers).toBe(31);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
  });

  it("maps staff.not_enough_idle_workers to words and re-reads", async () => {
    const get = vi.spyOn(api, "getStaff").mockResolvedValue(staff({ permanentWorkers: 42, idleWorkers: 2 }));
    vi.spyOn(api, "retireStaff").mockRejectedValue(new ApiError(409, "staff.not_enough_idle_workers", "raw"));
    renderPage();
    const form = await screen.findByRole("form", { name: "Retire idle staff" });
    fireEvent.click(within(form).getByRole("button", { name: "Retire" }));
    expect((await screen.findByRole("alert")).textContent).toBe("You do not have that many idle workers. The numbers have been refreshed.");
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2));
  });
});
