import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { renderWithClient } from "../../../shared/testing/render";
import * as api from "../api/staffApi";
import { StaffSchema } from "../api/staffApi";
import { perksText } from "../model/workforce";
import { managers, staff, trainedStaff } from "../testing/fixtures";
import { StaffPage } from "./StaffPage";

function renderPage() {
  return renderWithClient(
    <MemoryRouter>
      <StaffPage />
    </MemoryRouter>
  );
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

/** Round 13 (brief U-e): the staff research perks. */
describe("staff research perks", () => {
  const perks = { hiringDiscountPercent: 20, trainingDiscountPercent: 25, managerCoverBonus: 10 };

  it("are additive in the schema", () => {
    expect(StaffSchema.parse(staff()).perks).toBeUndefined();
    expect(StaffSchema.parse(staff({ perks })).perks).toEqual(perks);
    expect(StaffSchema.safeParse({ ...staff(), perks: { ...perks, managerCoverBonus: null } }).success).toBe(false);
  });

  it("name only what a research has given", () => {
    expect(perksText(perks)).toBe("hiring 20 % cheaper, training 25 % cheaper, each manager covers 10 more workers.");
    expect(perksText({ ...perks, trainingDiscountPercent: 0, managerCoverBonus: 0 })).toBe("hiring 20 % cheaper.");
    expect(perksText({ hiringDiscountPercent: 0, trainingDiscountPercent: 0, managerCoverBonus: 0 })).toBeNull();
  });

  it("show as a line, and the cost previews use the effective costs of the answer", async () => {
    const base = trainedStaff();
    vi.spyOn(api, "getStaff").mockResolvedValue({
      ...base,
      perks,
      wages: { ...base.wages!, hiringCost: 240, trainingCost: { ENTRY: 300, PROFESSIONAL: 675, MANAGER: 1_875 } },
      managers: managers({ coverPerManager: 50 })
    });
    renderPage();
    const line = await screen.findByTestId("staff-perks");
    expect(line.textContent).toContain("Research perks: hiring 20 % cheaper, training 25 % cheaper");
    expect(within(line).getByRole("link", { name: "Staff research" }).getAttribute("href")).toBe("/research");
    fireEvent.change(screen.getByLabelText("Agency workers to hire permanently"), { target: { value: "10" } });
    expect(screen.getByTestId("hire-hint").textContent).toContain("One-off cost: 2,400 cash.");
    expect(screen.getByTestId("train-hint").textContent).toContain("Cost: 300 cash (300 per worker).");
    expect(screen.getByTestId("managers").textContent).toContain("covers up to 50 permanent workers");
  });

  it("say none yet at all zeros, and no line at all without the block", async () => {
    vi.spyOn(api, "getStaff").mockResolvedValue(staff({ perks: { hiringDiscountPercent: 0, trainingDiscountPercent: 0, managerCoverBonus: 0 } }));
    renderPage();
    expect((await screen.findByTestId("staff-perks")).textContent).toContain("none yet.");
    cleanup();
    vi.spyOn(api, "getStaff").mockResolvedValue(staff());
    renderPage();
    await screen.findByTestId("staff-counts");
    expect(screen.queryByTestId("staff-perks")).toBeNull();
  });
});
