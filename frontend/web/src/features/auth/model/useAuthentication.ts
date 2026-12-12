import { useMutation } from "@tanstack/react-query";
import { AuthResponse, login, register } from "../api/authApi";

export type Credentials =
  | { mode: "login"; username: string; password: string }
  | { mode: "register"; username: string; email: string; password: string };

/** Log in or register: a write, so a mutation. Nothing is cached; the token goes to the session. */
export function useAuthentication() {
  return useMutation<AuthResponse, Error, Credentials>({
    mutationFn: (c) => (c.mode === "login" ? login(c.username, c.password) : register(c.username, c.email, c.password))
  });
}
