import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderWithClient } from "../../../shared/testing/render";
import * as authApi from "../api/authApi";
import { AuthPage } from "./AuthPage";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const type = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe("AuthPage", () => {
  it("logs in and hands the server's answer to the app", async () => {
    const answer = { userId: "u-1", username: "pilot1", token: "jwt" };
    let finish: (a: typeof answer) => void = () => {};
    const login = vi.spyOn(authApi, "login").mockReturnValue(new Promise((resolve) => (finish = resolve)));
    const onAuthenticated = vi.fn();
    renderWithClient(<AuthPage onAuthenticated={onAuthenticated} />);

    type("Username", "pilot1");
    type("Password", "secret");
    fireEvent.click(screen.getAllByRole("button", { name: "Log in" }).find((b) => b.getAttribute("type") === "submit")!);

    await waitFor(() => expect(login).toHaveBeenCalledWith("pilot1", "secret"));
    expect(await screen.findByRole("button", { name: "Please wait…" })).toHaveProperty("disabled", true);
    finish(answer);
    await waitFor(() => expect(onAuthenticated).toHaveBeenCalledWith(answer));
  });

  it("registers with the email, and shows the server's rejection", async () => {
    const register = vi.spyOn(authApi, "register").mockRejectedValue(new ApiError(409, "auth.username_taken", "Username is taken"));
    renderWithClient(<AuthPage onAuthenticated={vi.fn()} />);

    fireEvent.click(screen.getByRole("tab", { name: "Register" }));
    type("Username", "pilot1");
    type("Email", "p@example.com");
    type("Password", "secret");
    fireEvent.click(screen.getByRole("button", { name: "Create account" }));

    expect((await screen.findByRole("alert")).textContent).toBe("Username is taken");
    expect(register).toHaveBeenCalledWith("pilot1", "p@example.com", "secret");
  });
});
