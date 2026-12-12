import { afterEach, describe, expect, it } from "vitest";
import { cleanup, fireEvent, screen } from "@testing-library/react";
import { useState } from "react";
import { CabinLayout } from "../api/fleetApi";
import { CabinSliders } from "./CabinSliders";
import { renderWithClient } from "../../../shared/testing/render";

const limits = { cabinUnits: 100, maxBusiness: 20, maxFirst: 8 };

function Harness({ initial, serverError = null }: { initial: CabinLayout; serverError?: string | null }) {
  const [cabin, setCabin] = useState(initial);
  return (
    <>
      <CabinSliders limits={limits} value={cabin} onChange={setCabin} serverError={serverError} />
      <span data-testid="layout">{`${cabin.economy}/${cabin.business}/${cabin.first}`}</span>
    </>
  );
}

const slider = (name: string) => screen.getByLabelText(`${name} seats`) as HTMLInputElement;
const layout = () => screen.getByTestId("layout").textContent;

afterEach(cleanup);

describe("CabinSliders", () => {
  it("has a labelled slider per class with the model's own scale", () => {
    renderWithClient(<Harness initial={{ economy: 100, business: 0, first: 0 }} />);
    expect(slider("Economy").max).toBe("100");
    expect(slider("Business").max).toBe("20");
    expect(slider("First").max).toBe("8");
    expect(screen.getByText(/100 seats · 100 of 100 cabin units used/)).toBeTruthy();
    expect(screen.getByText("0 left")).toBeTruthy();
  });

  it("clamps a class so the cabin space is never exceeded (business takes 2 units)", () => {
    renderWithClient(<Harness initial={{ economy: 90, business: 0, first: 0 }} />);
    fireEvent.change(slider("Business"), { target: { value: "20" } });
    expect(layout()).toBe("90/5/0"); // 10 units left → 5 Business
    expect(screen.getByText("0 left")).toBeTruthy();
  });

  it("clamps First at 3 units per seat and at its class cap", () => {
    renderWithClient(<Harness initial={{ economy: 0, business: 0, first: 0 }} />);
    fireEvent.change(slider("First"), { target: { value: "8" } });
    expect(layout()).toBe("0/0/8");
    fireEvent.change(slider("Economy"), { target: { value: "100" } });
    expect(layout()).toBe("76/0/8"); // 100 − 24
  });

  it("shows the space left and fills it with Economy on request", () => {
    renderWithClient(<Harness initial={{ economy: 10, business: 20, first: 8 }} />);
    expect(screen.getByText("26 left")).toBeTruthy(); // 10 + 40 + 24 = 74
    fireEvent.click(screen.getByRole("button", { name: "Fill the rest with Economy" }));
    expect(layout()).toBe("36/20/8");
    expect((screen.getByRole("button", { name: "Fill the rest with Economy" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("asks for at least one seat when every slider is at zero", () => {
    renderWithClient(<Harness initial={{ economy: 0, business: 0, first: 0 }} />);
    expect(screen.getByRole("alert").textContent).toBe("Add at least one seat.");
  });

  it("shows the server's rejection under the sliders", () => {
    renderWithClient(<Harness initial={{ economy: 10, business: 0, first: 0 }} serverError="These seats do not fit." />);
    expect(screen.getByRole("alert").textContent).toBe("These seats do not fit.");
  });
});
