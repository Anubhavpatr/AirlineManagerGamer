import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { renderWithClient } from "../../../shared/testing/render";
import { ScheduleEditor } from "./ScheduleEditor";
import { UtilisationMeter } from "./UtilisationMeter";

const SUNDAY_22 = 6 * 1_440 + 22 * 60;

function renderEditor(initial: number[], roundTripMinutes = 600, onSave = vi.fn(async () => null as string | null)) {
  renderWithClient(<ScheduleEditor routeLabel="DXB → LHR" initial={initial} roundTripMinutes={roundTripMinutes} onSave={onSave} onCancel={() => {}} />);
  return onSave;
}

const blocks = () => Array.from(document.querySelectorAll<HTMLElement>(".schedule__block")).map((b) => Number(b.dataset.departure));
const meter = () => screen.getByRole("meter", { name: "Utilisation" });

afterEach(cleanup);

describe("ScheduleEditor", () => {
  it("draws 7 labelled day columns of 24 hour buttons, the round trip and the utilisation", () => {
    renderEditor([0]);
    for (const day of ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]) {
      expect(screen.getByRole("group", { name: day })).toBeTruthy();
    }
    expect(screen.getAllByRole("button", { name: /^Add departure / })).toHaveLength(7 * 24);
    expect(screen.getByText("10 h")).toBeTruthy();
    expect(screen.getByRole("button", { name: "Remove departure Monday 00:00 to Monday 10:00" })).toBeTruthy();
    expect(meter().getAttribute("aria-valuenow")).toBe("5");
    expect(screen.getByText("1 departure a week")).toBeTruthy();
  });

  it("adds a departure on an hour, refuses an overlapping one with feedback, and removes a block", () => {
    renderEditor([0]);
    fireEvent.click(screen.getByRole("button", { name: "Add departure Monday 12:00" }));
    expect(blocks()).toEqual([0, 720]);
    expect(screen.getByRole("status").textContent).toBe("Departure added: Monday 12:00 to Monday 22:00.");

    fireEvent.click(screen.getByRole("button", { name: "Add departure Monday 05:00" }));
    expect(blocks()).toEqual([0, 720]);
    expect(screen.getByRole("status").textContent).toBe("A departure at Monday 05:00 would overlap the round trip Monday 00:00 to Monday 10:00.");

    fireEvent.click(screen.getByRole("button", { name: "Remove departure Monday 00:00 to Monday 10:00" }));
    expect(blocks()).toEqual([720]);
    expect(screen.getByText("1 departure a week")).toBeTruthy();
  });

  it("snaps a pointer click to the quarter hour it hit", () => {
    renderEditor([]);
    const cell = screen.getByRole("button", { name: "Add departure Tuesday 06:00" });
    vi.spyOn(cell, "getBoundingClientRect").mockReturnValue({ top: 100, height: 40, bottom: 140, left: 0, right: 10, width: 10, x: 0, y: 100, toJSON: () => ({}) });
    fireEvent.click(cell, { detail: 1, clientY: 121 }); // just past half the hour: the third quarter
    expect(blocks()).toEqual([1_440 + 6 * 60 + 30]);
  });

  it("adds a precise departure from the day and time fields", () => {
    renderEditor([]);
    fireEvent.change(screen.getByLabelText("Day"), { target: { value: "1" } });
    fireEvent.change(screen.getByLabelText("Departure time"), { target: { value: "06:22" } });
    fireEvent.click(screen.getByRole("button", { name: "Add departure" }));
    expect(blocks()).toEqual([1_440 + 6 * 60 + 15]);
  });

  it("draws a Sunday-night block on both ends of the week, and checks overlap across the wrap", () => {
    renderEditor([SUNDAY_22]);
    const segments = document.querySelectorAll<HTMLElement>(`.schedule__block[data-departure="${SUNDAY_22}"]`);
    expect(segments).toHaveLength(2);
    expect(segments[0]!.closest("[role=group]")!.getAttribute("aria-label")).toBe("Monday");
    expect(segments[0]!.className).toContain("schedule__block--continued");
    expect(segments[1]!.closest("[role=group]")!.getAttribute("aria-label")).toBe("Sunday");
    expect(screen.getByRole("button", { name: "Remove departure Sunday 22:00 to Monday 08:00" })).toBe(segments[1]);

    fireEvent.click(screen.getByRole("button", { name: "Add departure Monday 07:00" }));
    expect(screen.getByRole("status").textContent).toMatch(/would overlap the round trip Sunday 22:00 to Monday 08:00/);
    fireEvent.click(screen.getByRole("button", { name: "Add departure Monday 08:00" }));
    expect(blocks().sort((a, b) => a - b)).toEqual([480, SUNDAY_22, SUNDAY_22]); // the new block, and both halves of the old one
  });

  it("fills the week back to back from Monday 00:00 and turns the utilisation green", () => {
    renderEditor([3_000]);
    expect(document.querySelector(".utilisation")!.getAttribute("data-level")).toBe("low");
    fireEvent.click(screen.getByRole("button", { name: "Fill the week" }));
    expect([...new Set(blocks())]).toEqual(Array.from({ length: 16 }, (_, i) => i * 600));
    expect(meter().getAttribute("aria-valuenow")).toBe("95");
    expect(document.querySelector(".utilisation")!.getAttribute("data-level")).toBe("good");
    expect(screen.getByText(/Meets the 90 % target/)).toBeTruthy();
  });

  it("marks overlaps from the server as feedback without blocking the save; the server decides", async () => {
    const onSave = renderEditor([0, 300]);
    expect(document.querySelectorAll(".schedule__block--clash")).toHaveLength(2);
    expect(screen.getByRole("alert").textContent).toMatch(/Some round trips overlap/);
    fireEvent.click(screen.getByRole("button", { name: "Add departure Wednesday 00:00" }));
    fireEvent.click(screen.getByRole("button", { name: "Save schedule" }));
    await waitFor(() => expect(onSave).toHaveBeenCalledWith([0, 300, 2_880]));
  });

  it("cannot save an empty or unchanged week, and shows the server's rejection", async () => {
    const onSave = renderEditor([0], 600, vi.fn(async () => "Two round trips in this week overlap. Move or remove one of them."));
    const save = screen.getByRole("button", { name: "Save schedule" }) as HTMLButtonElement;
    expect(save.disabled).toBe(true); // unchanged
    fireEvent.click(screen.getByRole("button", { name: "Clear" }));
    expect(save.disabled).toBe(true);
    expect(document.getElementById(save.getAttribute("aria-describedby")!)!.textContent).toBe("Add at least one departure to save the week.");

    fireEvent.click(screen.getByRole("button", { name: "Add departure Friday 09:00" }));
    fireEvent.click(save);
    expect((await screen.findByRole("alert")).textContent).toBe("Two round trips in this week overlap. Move or remove one of them.");
    expect(onSave).toHaveBeenCalledWith([4 * 1_440 + 540]);
  });

  it("is one tab stop that arrow keys move through, Enter adding at the full hour", () => {
    renderEditor([]);
    const first = screen.getByRole("button", { name: "Add departure Monday 00:00" });
    expect(first.tabIndex).toBe(0);
    first.focus();
    fireEvent.keyDown(first, { key: "ArrowDown" });
    fireEvent.keyDown(document.activeElement!, { key: "ArrowRight" });
    const target = screen.getByRole("button", { name: "Add departure Tuesday 01:00" });
    expect(document.activeElement).toBe(target);
    expect(target.tabIndex).toBe(0);
    expect(first.tabIndex).toBe(-1);
    fireEvent.click(target); // what Enter on a button does (detail 0)
    expect(blocks()).toEqual([1_440 + 60]);
  });
});

describe("UtilisationMeter", () => {
  it("is green at 90 % or more and amber below, with words, never showing 90 in amber", () => {
    const { rerender } = renderWithClient(<UtilisationMeter fraction={0.8999} />);
    expect(document.querySelector(".utilisation")!.className).toContain("utilisation--low");
    expect(screen.getByText("89 % of the week · Below the 90 % target")).toBeTruthy();
    rerender(<UtilisationMeter fraction={0.9} />);
    expect(document.querySelector(".utilisation")!.className).toContain("utilisation--good");
    expect(screen.getByText("90 % of the week · Meets the 90 % target")).toBeTruthy();
    expect(screen.getByRole("meter", { name: "Utilisation" }).getAttribute("aria-valuetext")).toBe("90 %, meets the 90 % target");
  });
});
