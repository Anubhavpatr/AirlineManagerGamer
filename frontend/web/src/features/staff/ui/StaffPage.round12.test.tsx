import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import { walletKeys } from "../../wallet/model/queryKeys";
import * as api from "../api/staffApi";
import { levels, managers, staff, trainedStaff, training, trainingOverview } from "../testing/fixtures";
import { StaffPage } from "./StaffPage";

/** Round 12 (brief Part 3): the Training section, its poll, the managers panel and the levels. */
function renderPage(timeoutMs = 10_000) {
  return renderWithClient(
    <MemoryRouter>
      <StaffPage pollOptions={{ intervalMs: 20, timeoutMs }} />
    </MemoryRouter>
  );
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("StaffPage: levels, areas, gauges and managers", () => {
  it("shows the levels next to the counts, the four areas with their characteristics and counts, and the gauges as meters", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(
      trainedStaff({
        levels: levels({ recruits: 0, entry: { GROUND: 8, CABIN: 0, COMMERCIAL: 0, TECHNICAL: 0 }, professional: { GROUND: 1, CABIN: 0, COMMERCIAL: 0, TECHNICAL: 0 }, managers: 1 }),
        training: trainingOverview(8, 1)
      })
    );
    renderPage();
    const lv = await screen.findByTestId("staff-levels");
    expect(within(lv).getByText("Entry level").nextElementSibling?.textContent).toBe("8");
    expect(within(lv).getByText("Managers").nextElementSibling?.textContent).toBe("1");

    const ground = screen.getByTestId("area-GROUND");
    expect(within(ground).getByRole("heading", { name: "Ground operations" })).toBeTruthy();
    expect(ground.textContent).toContain("Raises Reliability, Safety, Value for money");
    expect(within(ground).getByText("Professionals").nextElementSibling?.textContent).toBe("1");
    const meters = within(ground).getAllByRole("meter");
    expect(meters).toHaveLength(3);
    expect(meters[0]!.getAttribute("aria-valuetext")).toBe("Reliability: 9 of 40 units, no full gauge yet, 0 points");
    expect(meters[0]!.getAttribute("aria-valuenow")).toBe("9");
    expect(meters[2]!.getAttribute("aria-valuetext")).toBe("Value for money: 0 of 40 units, no full gauge yet, 0 points");
    expect(screen.getAllByTestId(/^area-/).map((a) => a.getAttribute("data-testid"))).toEqual(["area-GROUND", "area-CABIN", "area-COMMERCIAL", "area-TECHNICAL"]);
  });

  it("shows a full gauge and the points from training", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff({ training: trainingOverview(30, 50) }));
    renderPage();
    const gauge = await screen.findByTestId("area-GROUND");
    expect(within(gauge).getAllByRole("meter")[0]!.getAttribute("aria-valuetext")).toBe("Reliability: 0 of 40 units, 2 full gauges, 20 points");
    expect(within(screen.getByTestId("training-points")).getByRole("row", { name: "Reliability 20" })).toBeTruthy();
    expect(within(screen.getByTestId("training-points")).getByRole("row", { name: "Safety 10" })).toBeTruthy();
  });

  it("managers panel: count, coverage of permanent − managers, saving per day; no warning within the ratio", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff({ managers: managers({ managers: 1, covered: 9, savingPerDay: 54 }) }));
    renderPage();
    const panel = await screen.findByTestId("managers");
    expect(within(panel).getByText("Coverage").nextElementSibling?.textContent).toBe("9 of 9 workers covered");
    expect(within(panel).getByText("Saving per day").nextElementSibling?.textContent).toBe("54 cash");
    expect(screen.queryByTestId("managers-warning")).toBeNull();
  });

  it("warns past the ratio with the surcharge", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(
      trainedStaff({ permanentWorkers: 51, managers: managers({ managers: 1, covered: 40, savingPerDay: 240, overRatio: true, surchargePerDay: 40 }) })
    );
    renderPage();
    const warning = await screen.findByTestId("managers-warning");
    expect(warning.getAttribute("role")).toBe("alert");
    expect(warning.textContent).toContain("40 cash more per day");
  });

  it("an older backend (no levels, training or managers) shows neither section", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff());
    renderPage();
    await screen.findByTestId("staff-counts");
    expect(screen.queryByTestId("staff-levels")).toBeNull();
    expect(screen.queryByRole("heading", { name: "Training" })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Managers" })).toBeNull();
  });
});

async function trainTenEntryInGround() {
  const form = await screen.findByRole("form", { name: "Train staff" });
  fireEvent.change(within(form).getByLabelText("Area"), { target: { value: "GROUND" } });
  fireEvent.change(within(form).getByLabelText("Training"), { target: { value: "ENTRY" } });
  const input = within(form).getByLabelText("Workers to train");
  fireEvent.change(input, { target: { value: "11" } });
  expect(within(form).getByTestId("train-hint").textContent).toBe("You have 10 eligible workers.");
  expect((within(form).getByRole("button", { name: "Train…" }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.change(input, { target: { value: "10" } });
  expect(within(form).getByTestId("train-hint").textContent).toBe("Cost: 4,000 cash (400 per worker). 10 eligible.");
  fireEvent.click(within(form).getByRole("button", { name: "Train…" }));
  const dialog = screen.getByRole("dialog", { name: "Train staff" });
  expect(dialog.textContent).toContain("Train 10 workers to entry level in Ground operations for 4,000 cash?");
  fireEvent.click(within(dialog).getByRole("button", { name: "Confirm training" }));
}

describe("StaffPage: the train form and its poll", () => {
  it("previews the cost per step and area from wages.trainingCost", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff({ levels: levels({ entry: { GROUND: 0, CABIN: 4, COMMERCIAL: 0, TECHNICAL: 0 } }) }));
    renderPage();
    const form = await screen.findByRole("form", { name: "Train staff" });
    fireEvent.change(within(form).getByLabelText("Training"), { target: { value: "PROFESSIONAL" } });
    expect(within(form).getByTestId("train-hint").textContent).toBe("There are no entry-level workers in Ground operations to train.");
    fireEvent.change(within(form).getByLabelText("Area"), { target: { value: "CABIN" } });
    fireEvent.change(within(form).getByLabelText("Workers to train"), { target: { value: "3" } });
    expect(within(form).getByTestId("train-hint").textContent).toBe("Cost: 2,700 cash (900 per worker). 4 eligible.");
  });

  it.each([
    ["TRAINED", { trained: 8 }, "8 workers trained to entry level in Ground operations. 2 workers no longer eligible: their share is refunded.", "status", true],
    ["REJECTED", {}, "The training of 10 workers was refused: not enough cash for 4,000. Nothing changed.", "alert", false],
    ["TIMED_OUT", {}, "The payment for the training of 10 workers took too long and was cancelled. Nothing changed; any late payment is refunded.", "alert", false]
  ] as const)("%s: confirms, polls GET /training/{id}, shows the outcome, stops and invalidates", async (status, extra, text, role, invalidatesCharacteristics) => {
    vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff());
    const post = vi.spyOn(api, "trainStaff").mockResolvedValue(training());
    const get = vi.spyOn(api, "getTraining").mockResolvedValueOnce(training()).mockResolvedValue(training({ status, ...extra }));
    const { client } = renderPage();
    await trainTenEntryInGround();
    expect(post).toHaveBeenCalledWith({ area: "GROUND", step: "ENTRY", workers: 10 });
    expect((await screen.findByTestId("training-status")).textContent).toContain("Paying 4,000 cash to train 10 workers to entry level in Ground operations…");
    client.setQueryData(walletKeys.me(), { cash: 1 });
    client.setQueryData(homeKeys.dashboard(), { cached: true });
    client.setQueryData(operationsKeys.characteristics(), { cached: true });
    await waitFor(() => expect(within(screen.getByTestId("training-status")).getByRole(role).textContent).toContain(text));
    expect(get).toHaveBeenCalledWith("t-1");
    expect(client.getQueryState(walletKeys.me())?.isInvalidated).toBe(true);
    expect(client.getQueryState(homeKeys.dashboard())?.isInvalidated).toBe(true);
    expect(client.getQueryState(operationsKeys.characteristics())?.isInvalidated).toBe(invalidatesCharacteristics);
    const reads = get.mock.calls.length;
    await new Promise((r) => setTimeout(r, 120));
    expect(get.mock.calls.length).toBe(reads); // the stop condition
  });

  it("locks the form while the training is pending", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff());
    vi.spyOn(api, "trainStaff").mockResolvedValue(training());
    vi.spyOn(api, "getTraining").mockResolvedValue(training());
    renderPage();
    await trainTenEntryInGround();
    await screen.findByTestId("training-status");
    await waitFor(() => expect((screen.getByRole("button", { name: "Train…" }) as HTMLButtonElement).disabled).toBe(true));
    expect(screen.getByTestId("train-hint").textContent).toMatch(/already being paid/);
  });

  it("follows a training found pending on load (training.pending)", async () => {
    const pending = training({ requestId: "t-7", workers: 2, cost: 1_800, step: "PROFESSIONAL" });
    vi.spyOn(api, "getStaff")
      .mockResolvedValueOnce(trainedStaff({ training: trainingOverview(0, 0, { pending }) }))
      .mockResolvedValue(trainedStaff({ training: trainingOverview(8, 2) }));
    const get = vi.spyOn(api, "getTraining").mockResolvedValueOnce(pending).mockResolvedValue({ ...pending, status: "TRAINED", trained: 2 });
    renderPage();
    expect((await screen.findByTestId("training-status")).textContent).toContain("Paying 1,800 cash to train 2 workers to professional in Ground operations…");
    await waitFor(() => expect(screen.getByTestId("training-status").textContent).toContain("2 workers trained to professional in Ground operations."));
    expect(get).toHaveBeenCalledWith("t-7");
    await waitFor(() => expect(within(screen.getByTestId("area-GROUND")).getByText("Professionals").nextElementSibling?.textContent).toBe("2"));
  });

  it("says when the payment takes longer than the poll, and checks again on demand", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff({ training: trainingOverview(0, 0, { pending: training() }) }));
    const get = vi.spyOn(api, "getTraining").mockResolvedValue(training());
    renderPage(100);
    expect(await screen.findByText(/Still processing. The payment for the training/, {}, { timeout: 2000 })).toBeTruthy();
    get.mockResolvedValue(training({ status: "TRAINED", trained: 10 }));
    fireEvent.click(screen.getByRole("button", { name: "Check again" }));
    await waitFor(() => expect(screen.getByTestId("training-status").textContent).toContain("10 workers trained"));
  });

  it.each([
    ["staff.not_enough_trainable_workers", 409, "You do not have that many workers who can take this training. The numbers have been refreshed."],
    ["staff.training_pending", 409, "A training is already being paid. Wait until it has settled, then try again."],
    ["staff.invalid_area", 400, "Choose one of the four training areas."],
    ["staff.invalid_training_step", 400, "Choose a training step: entry level, professional or manager."],
    ["staff.invalid_workers", 400, "Enter a whole number of workers, at least 1."]
  ])("maps %s to words (and re-reads the counts when stale)", async (code, status, text) => {
    const get = vi.spyOn(api, "getStaff").mockResolvedValue(trainedStaff());
    vi.spyOn(api, "trainStaff").mockRejectedValue(new ApiError(status, code, "raw"));
    renderPage();
    await trainTenEntryInGround();
    expect((await screen.findByRole("alert")).textContent).toBe(text);
    if (status === 409) await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(1));
  });
});
