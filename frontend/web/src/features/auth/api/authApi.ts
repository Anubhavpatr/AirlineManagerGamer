import { request } from "../../../shared/api/httpClient";

/** Mirrors auth-service's AuthResponse. */
export interface AuthResponse {
  userId: string;
  username: string;
  token: string;
}

export function register(username: string, email: string, password: string): Promise<AuthResponse> {
  return request<AuthResponse>("POST", "/auth/register", { username, email, password });
}

export function login(username: string, password: string): Promise<AuthResponse> {
  return request<AuthResponse>("POST", "/auth/login", { username, password });
}
