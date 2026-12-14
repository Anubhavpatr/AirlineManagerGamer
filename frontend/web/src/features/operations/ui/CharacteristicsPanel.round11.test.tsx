import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { servicesPartText } from "../model/characteristics";
import { characteristics } from "../testing/fixtures";
import { CharacteristicsPanel } from "./CharacteristicsPanel";

/** Round 11 (brief Part 3): the additive services part of each characteristic. Props only: no server state. */
function renderPanel(c = characteristics()) {
  return render(
    <MemoryRouter>
      <CharacteristicsPanel characteristics={c} gameClock={null} saving={false} spendingError={null} rejectedUntil={null} onSaveSpending={() => {}} />
    </MemoryRouter>
  );
}

afterEach(cleanup);

describe("CharacteristicsPanel: services part", () => {
  it("shows the services part per characteristic when present and non-zero, SAFETY included", () => {
    renderPanel(characteristics({ services: { VALUE_FOR_MONEY: -7, COMFORT: 14, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 20 } }));
    expect(screen.getByTestId("characteristic-VALUE_FOR_MONEY-services").textContent).toBe("−7 from services");
    expect(screen.getByTestId("characteristic-COMFORT-services").textContent).toBe("+14 from services");
    expect(screen.getByTestId("characteristic-SAFETY-services").textContent).toBe("+20 from services");
    expect(screen.queryByTestId("characteristic-RELIABILITY-services")).toBeNull();
    expect(screen.getByRole("link", { name: "Services" }).getAttribute("href")).toBe("/services");
  });

  it("shows nothing when the backend does not send it", () => {
    renderPanel();
    expect(screen.queryByTestId(/-services$/)).toBeNull();
  });

  it("servicesPartText", () => {
    expect(servicesPartText(undefined)).toBeNull();
    expect(servicesPartText(null)).toBeNull();
    expect(servicesPartText(0)).toBeNull();
    expect(servicesPartText(28)).toBe("+28 from services");
    expect(servicesPartText(-14)).toBe("−14 from services");
  });
});
