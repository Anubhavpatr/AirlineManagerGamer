import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import * as networkApi from "../api/networkApi";
import * as worldApi from "../api/worldApi";
import { audit, CONTINENTS, EU_COUNTRIES, hub, LGW, LHR, MAN, routeQuote, routeView } from "../testing/fixtures";
import { NewRoutePage } from "./NewRoutePage";
import { renderWithClient } from "../../../shared/testing/render";

function renderPage() {
  renderWithClient(
    <MemoryRouter>
      <NewRoutePage />
    </MemoryRouter>
  );
}

/** Browse World → Europe → United Kingdom and choose an airport. */
async function chooseDestination(name: string) {
  fireEvent.click(await screen.findByRole("button", { name: /^Europe/ }));
  fireEvent.click(await screen.findByRole("button", { name: /^United Kingdom/ }));
  const choose = await screen.findByRole("button", { name: new RegExp(`^Choose ${name}`) });
  await waitFor(() => expect((choose as HTMLButtonElement).disabled).toBe(false));
  fireEvent.click(choose);
  return screen.findByRole("region", { name: /→/ });
}

const tick = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms));

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  vi.spyOn(networkApi, "listHubs").mockResolvedValue([hub()]);
  vi.spyOn(networkApi, "listRoutes").mockResolvedValue([]);
  vi.spyOn(networkApi, "listAudits").mockResolvedValue([]);
  vi.spyOn(networkApi, "quoteRoute").mockImplementation(async (from, to) => routeQuote(to, { from }));
  vi.spyOn(worldApi, "listContinents").mockResolvedValue(CONTINENTS);
  vi.spyOn(worldApi, "listCountries").mockResolvedValue(EU_COUNTRIES);
  vi.spyOn(worldApi, "listCountryAirports").mockResolvedValue([LHR, LGW, MAN]);
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("NewRoutePage: hubs", () => {
  it("starts from the only hub without asking", async () => {
    renderPage();
    expect((await screen.findByText(/From your hub/)).textContent).toBe("From your hub DXB · Dubai International, Dubai");
    expect(screen.queryByLabelText("Hub")).toBeNull();
  });

  it("lets the player pick the hub when there is more than one, and quotes from it", async () => {
    vi.mocked(networkApi.listHubs).mockResolvedValue([
      hub(),
      hub({ hubId: "h-2", iata: "MAN", name: "Manchester", city: "Manchester", free: false, price: 380_000 }),
      hub({ hubId: "h-3", iata: "LGW", status: "CANCELLED", cancelReason: "wallet.insufficient_funds" })
    ]);
    renderPage();

    const select = (await screen.findByLabelText("Hub")) as HTMLSelectElement;
    expect(Array.from(select.options).map((o) => o.value)).toEqual(["DXB", "MAN"]); // ACTIVE hubs only
    fireEvent.change(select, { target: { value: "MAN" } });
    fireEvent.click(await screen.findByRole("button", { name: /^Europe/ }));
    fireEvent.click(await screen.findByRole("button", { name: /^United Kingdom/ }));

    await waitFor(() => expect(networkApi.quoteRoute).toHaveBeenCalledWith("MAN", "LHR"));
    expect(networkApi.quoteRoute).not.toHaveBeenCalledWith("MAN", "MAN");
    expect(within(screen.getByTestId("airport-MAN")).getByText("This is your hub")).toBeTruthy();
  });

  it("asks for a hub first when the player has no ACTIVE hub", async () => {
    vi.mocked(networkApi.listHubs).mockResolvedValue([]);
    renderPage();

    const notice = await screen.findByRole("region", { name: "You need a hub first" });
    expect(within(notice).getByRole("link", { name: "Choose your first hub (free)" }).getAttribute("href")).toBe("/hubs");
    expect(worldApi.listCountries).not.toHaveBeenCalled();
    expect(screen.queryByRole("heading", { name: "Choose a destination" })).toBeNull();
  });
});

describe("NewRoutePage: audit panel", () => {
  it("confirms before paying, shows the server's cost while paying, then the results", async () => {
    const request = vi.spyOn(networkApi, "requestAudit").mockResolvedValue({ auditId: "a-9", status: "PENDING_PAYMENT", cost: 50_000 });
    const pending = audit({ auditId: "a-9", status: "PENDING_PAYMENT", completedAt: null, result: null });
    vi.spyOn(networkApi, "getAudit").mockResolvedValueOnce(pending).mockResolvedValue(audit({ auditId: "a-9" }));
    renderPage();
    const panel = await chooseDestination("Heathrow");
    await waitFor(() => expect(networkApi.listAudits).toHaveBeenCalledWith("DXB", "LHR"));

    fireEvent.click(await within(panel).findByRole("button", { name: "Audit this route" }));
    const confirm = within(panel).getByRole("group", { name: "Confirm the audit" });
    expect(confirm.textContent).toContain("Pay for an audit of DXB → LHR?");
    expect(confirm.textContent).toContain("The fee depends on LHR's traffic");
    expect(request).not.toHaveBeenCalled();
    fireEvent.click(within(confirm).getByRole("button", { name: "Pay for the audit" }));

    await waitFor(() => expect(request).toHaveBeenCalledWith({ from: "DXB", to: "LHR" }));
    expect((await within(panel).findByText(/Audit requested/)).textContent).toContain("Paying 50,000 cash…");
    expect(within(panel).queryByRole("group", { name: "Audit result" })).toBeNull();

    await tick(1500); // still pending
    expect(within(panel).queryByRole("group", { name: "Audit result" })).toBeNull();
    await tick(1500); // completed

    const result = await within(panel).findByRole("group", { name: "Audit result" });
    expect(within(result).getByRole("img", { name: "Traffic 5 of 5 stars" })).toBeTruthy();
    expect(result.textContent).toContain("4,450 cash");
    expect(result.textContent).toContain("Category 8");
    const demand = within(result).getByRole("table", { name: "Weekly demand, passengers each way" });
    expect(within(demand).getAllByRole("cell").map((c) => c.textContent)).toEqual(["1,960", "368", "122"]);
    expect(within(panel).queryByText(/Audit requested/)).toBeNull();
    expect(within(panel).getByRole("button", { name: "Audit again" })).toBeTruthy();
  });

  it("shows an earlier audit's result and its cost before paying again", async () => {
    vi.mocked(networkApi.listAudits).mockResolvedValue([audit({ cost: 40_000 })]);
    renderPage();
    const panel = await chooseDestination("Heathrow");

    expect(await within(panel).findByRole("group", { name: "Audit result" })).toBeTruthy();
    fireEvent.click(within(panel).getByRole("button", { name: "Audit again" }));
    expect(within(panel).getByRole("group", { name: "Confirm the audit" }).textContent).toContain("The last audit of this route cost 40,000 cash.");
  });

  it("explains a cancelled audit and a rejected request in plain words", async () => {
    vi.spyOn(networkApi, "requestAudit").mockResolvedValue({ auditId: "a-9", status: "PENDING_PAYMENT", cost: 50_000 });
    vi.spyOn(networkApi, "getAudit").mockResolvedValue(
      audit({ auditId: "a-9", status: "CANCELLED", cancelReason: "wallet.insufficient_funds", completedAt: null, result: null })
    );
    renderPage();
    const panel = await chooseDestination("Heathrow");
    fireEvent.click(await within(panel).findByRole("button", { name: "Audit this route" }));
    fireEvent.click(within(panel).getByRole("button", { name: "Pay for the audit" }));
    await within(panel).findByText(/Audit requested/);
    await tick(1500);
    expect(await within(panel).findByText("The last audit was cancelled. Not enough cash to pay the audit fee.")).toBeTruthy();

    vi.mocked(networkApi.requestAudit).mockRejectedValue(new ApiError(409, "network.hub_required", "raw"));
    fireEvent.click(within(panel).getByRole("button", { name: "Audit this route" }));
    fireEvent.click(within(panel).getByRole("button", { name: "Pay for the audit" }));
    expect((await within(panel).findByRole("alert")).textContent).toBe("Routes start at one of your hubs. This airport is not an active hub of yours.");
  });
});

describe("NewRoutePage: open route", () => {
  it("shows the net price, the struck gross price, the discount and the next discount, then opens after confirming", async () => {
    const open = vi.spyOn(networkApi, "openRoute").mockResolvedValue({ routeId: "r-9", status: "PENDING_PAYMENT", cost: 179_760, grossCost: 599_200, discountPercent: 70 });
    const pending = routeView({ routeId: "r-9", status: "PENDING_PAYMENT", openedAt: null });
    vi.spyOn(networkApi, "getRoute").mockResolvedValueOnce(pending).mockResolvedValue(routeView({ routeId: "r-9" }));
    renderPage();
    const panel = await chooseDestination("Heathrow");

    const price = await within(panel).findByText("179,760 cash");
    const line = price.closest("p")!;
    expect(line.querySelector("s")!.textContent).toBe("was 599,200");
    expect(within(line).getByText("−70 %")).toBeTruthy();
    expect(within(panel).getByText(/Subsidies shrink with every route you open at DXB/).textContent).toContain("the next route from DXB gets 60 % off");

    fireEvent.click(within(panel).getByRole("button", { name: "Open route" }));
    const confirm = within(panel).getByRole("group", { name: "Confirm the new route" });
    expect(confirm.textContent).toContain("Open DXB → LHR for 179,760 cash?");
    expect(open).not.toHaveBeenCalled();
    fireEvent.click(within(confirm).getByRole("button", { name: "Yes, open it" }));

    await waitFor(() => expect(open).toHaveBeenCalledWith({ from: "DXB", to: "LHR" }));
    expect((await within(panel).findByText(/Route requested/)).textContent).toContain("Paying 179,760 cash…");
    await tick(3000);
    expect(await within(panel).findByText("Route DXB → LHR is open.")).toBeTruthy();
    expect(within(panel).getByRole("link", { name: "See your routes" }).getAttribute("href")).toBe("/network");
    expect(within(panel).queryByText(/price changed/)).toBeNull();
    await waitFor(() => expect(networkApi.listRoutes).toHaveBeenCalledTimes(2)); // the pair is taken now
  });

  it("says so when the charge differs from the quote (a race at the same hub)", async () => {
    vi.spyOn(networkApi, "openRoute").mockResolvedValue({ routeId: "r-9", status: "PENDING_PAYMENT", cost: 239_680, grossCost: 599_200, discountPercent: 60 });
    vi.spyOn(networkApi, "getRoute").mockResolvedValue(routeView({ routeId: "r-9", status: "PENDING_PAYMENT", openedAt: null }));
    renderPage();
    const panel = await chooseDestination("Heathrow");
    fireEvent.click(await within(panel).findByRole("button", { name: "Open route" }));
    fireEvent.click(within(panel).getByRole("button", { name: "Yes, open it" }));

    expect(await within(panel).findByText("The price changed to 239,680 cash because another route was opened at DXB at the same time.")).toBeTruthy();
  });

  it("points to a new hub when no subsidy is left", async () => {
    vi.mocked(networkApi.quoteRoute).mockImplementation(async (from, to) =>
      routeQuote(to, { from, discountPercent: 0, nextDiscountPercent: 0, price: 599_200, routesOpenedAtHub: 30 })
    );
    renderPage();
    const panel = await chooseDestination("Heathrow");

    const line = (await within(panel).findByText("599,200 cash")).closest("p")!;
    expect(line.querySelector("s")).toBeNull();
    expect(within(panel).getByText(/No subsidy is left at DXB/)).toBeTruthy();
    expect(within(panel).getByRole("link", { name: "Buy another hub" }).getAttribute("href")).toBe("/hubs");
  });

  it.each([
    ["network.too_close", 400, "These airports are less than 100 km apart. Pick a destination further away."],
    ["network.hub_required", 409, "Routes start at one of your hubs. This airport is not an active hub of yours."],
    ["network.route_exists", 409, "You already fly, or have requested, a route between these two airports."]
  ])("explains %s from the server in plain words", async (code, status, message) => {
    vi.spyOn(networkApi, "openRoute").mockRejectedValue(new ApiError(status, code, "raw detail"));
    renderPage();
    const panel = await chooseDestination("Heathrow");
    fireEvent.click(await within(panel).findByRole("button", { name: "Open route" }));
    fireEvent.click(within(panel).getByRole("button", { name: "Yes, open it" }));

    expect((await within(panel).findByRole("alert")).textContent).toBe(message);
    expect(within(panel).queryByText("raw detail")).toBeNull();
  });

  it("says 'still processing' after about 30 s and can check again", async () => {
    vi.spyOn(networkApi, "openRoute").mockResolvedValue({ routeId: "r-9", status: "PENDING_PAYMENT", cost: 179_760 });
    const get = vi.spyOn(networkApi, "getRoute").mockResolvedValue(routeView({ routeId: "r-9", status: "PENDING_PAYMENT", openedAt: null }));
    renderPage();
    const panel = await chooseDestination("Heathrow");
    fireEvent.click(await within(panel).findByRole("button", { name: "Open route" }));
    fireEvent.click(within(panel).getByRole("button", { name: "Yes, open it" }));
    await within(panel).findByText(/Route requested/);

    await tick(30_000);
    expect(await within(panel).findByText(/Still processing/)).toBeTruthy();
    get.mockResolvedValue(routeView({ routeId: "r-9" }));
    fireEvent.click(within(panel).getByRole("button", { name: "Check again" }));
    await tick(1500);
    expect(await within(panel).findByText("Route DXB → LHR is open.")).toBeTruthy();
  });
});
