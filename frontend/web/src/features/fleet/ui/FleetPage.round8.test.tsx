import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as networkApi from "../../network/api/networkApi";
import * as researchApi from "../../research/api/researchApi";
import { item, overview } from "../../research/testing/fixtures";
import * as fleetApi from "../api/fleetApi";
import { AircraftModelSchema } from "../api/fleetApi";
import { FLEET_ERROR_MESSAGES, lockedModelText } from "../model/messages";
import { activeRoute, model } from "../testing/fixtures";
import { FleetPage } from "./FleetPage";

/** Round 8: models locked behind an aircraft research (brief sections C.1 and D). */
const open = model();
const locked = model({ modelId: "AL-140", name: "Aerolis 140", locked: true, unlockResearchId: "AIR-AL-140" });
const research = overview({ items: [...overview().items, item({ researchId: "AIR-AL-140", track: "AIRCRAFT", name: "Aerolis AL-140 programme" })] });

function renderPage() {
  renderWithClient(
    <MemoryRouter>
      <FleetPage pollOptions={{ intervalMs: 20, timeoutMs: 10_000 }} />
    </MemoryRouter>
  );
}

beforeEach(() => {
  vi.spyOn(networkApi, "listRoutes").mockResolvedValue([activeRoute()]);
  vi.spyOn(fleetApi, "listAircraft").mockResolvedValue([]);
  vi.spyOn(researchApi, "getResearchOverview").mockResolvedValue(research);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("aircraft model lock: schema and words", () => {
  it("accepts locked and unlockResearchId, null or absent", () => {
    expect(AircraftModelSchema.safeParse(locked).success).toBe(true);
    expect(AircraftModelSchema.safeParse({ ...open, locked: null, unlockResearchId: null }).success).toBe(true);
    expect(AircraftModelSchema.safeParse(open).success).toBe(true);
    expect(AircraftModelSchema.safeParse({ ...open, locked: "yes" }).success).toBe(false);
  });

  it("uses one sentence for the disabled button and the server's fleet.model_locked", () => {
    expect(lockedModelText("Aerolis AL-140 programme")).toBe("Locked: finish the research Aerolis AL-140 programme to order this model.");
    expect(FLEET_ERROR_MESSAGES["fleet.model_locked"]).toBe(lockedModelText(null));
  });
});

describe("FleetPage: locked models", () => {
  it("shows a lock and the research needed by name with a link, and disables ordering with that reason", async () => {
    vi.spyOn(fleetApi, "listModels").mockResolvedValue([open, locked]);
    renderPage();
    const card = await screen.findByTestId("model-AL-140");
    expect(within(card).getByRole("img", { name: "Locked" })).toBeTruthy();
    const reason = await within(card).findByText(/Locked: finish the research Aerolis AL-140 programme to order this model\./);
    expect(within(card).getByRole("link", { name: "Go to research" }).getAttribute("href")).toBe("/research");
    const buy = within(card).getByRole("button", { name: "Buy Aerolis 140" }) as HTMLButtonElement;
    expect(buy.disabled).toBe(true);
    expect(buy.getAttribute("aria-describedby")).toBe(reason.id);

    const openCard = screen.getByTestId(`model-${open.modelId}`);
    expect(within(openCard).queryByRole("img", { name: "Locked" })).toBeNull();
    expect((within(openCard).getByRole("button", { name: `Buy ${open.name}` }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("maps the server's fleet.model_locked (stale catalogue) to the same message", async () => {
    vi.spyOn(fleetApi, "listModels").mockResolvedValue([{ ...locked, locked: false }]);
    vi.spyOn(fleetApi, "buyAircraft").mockRejectedValue(new ApiError(409, "fleet.model_locked", "raw"));
    renderPage();
    const card = await screen.findByTestId("model-AL-140");
    fireEvent.click(within(card).getByRole("button", { name: "Buy Aerolis 140" }));
    const dialog = screen.getByRole("dialog");
    await vi.waitFor(() => expect(researchApi.getResearchOverview).toHaveBeenCalled());
    fireEvent.click(within(dialog).getByRole("button", { name: /buy|order/i }));
    expect((await within(dialog).findByRole("alert")).textContent).toBe("Locked: finish the research Aerolis AL-140 programme to order this model.");
  });

  it("does not read the research tree when no model needs a research", async () => {
    vi.spyOn(fleetApi, "listModels").mockResolvedValue([open]);
    renderPage();
    await screen.findByTestId(`model-${open.modelId}`);
    expect(researchApi.getResearchOverview).not.toHaveBeenCalled();
  });
});
