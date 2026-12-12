import { z } from "zod";
import { httpPost } from "../../../shared/api/httpClient";

/** Mirrors auth-service's AuthResponse. Versioned with the backend: change both together. */
export const AuthResponseSchema = z.object({
  userId: z.string(),
  username: z.string(),
  token: z.string().min(1)
});
export type AuthResponse = z.infer<typeof AuthResponseSchema>;

export function register(username: string, email: string, password: string): Promise<AuthResponse> {
  return httpPost("/auth/register", { username, email, password }, AuthResponseSchema);
}

export function login(username: string, password: string): Promise<AuthResponse> {
  return httpPost("/auth/login", { username, password }, AuthResponseSchema);
}
