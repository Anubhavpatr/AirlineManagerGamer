const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "/api";

export interface AuthResponse {
  username: string;
  token: string;
}

async function postJson<T>(path: string, body: unknown): Promise<T> {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body)
  });

  if (!response.ok) {
    const text = await response.text();
    throw new Error(`Request to ${path} failed (${response.status}): ${text}`);
  }

  return response.json() as Promise<T>;
}

export function register(username: string, email: string, password: string): Promise<AuthResponse> {
  return postJson<AuthResponse>("/auth/register", { username, email, password });
}

export function login(username: string, password: string): Promise<AuthResponse> {
  return postJson<AuthResponse>("/auth/login", { username, password });
}
