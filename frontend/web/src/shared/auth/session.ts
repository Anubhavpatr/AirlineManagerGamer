/**
 * The logged-in session: the access token from auth-service and the username to greet.
 * Kept in sessionStorage so a reload keeps you logged in but closing the tab does not.
 */
export interface Session {
  token: string;
  username: string;
}

const KEY = "airline-manager.session";

export function loadSession(): Session | null {
  const raw = sessionStorage.getItem(KEY);
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as Session;
    return parsed.token ? parsed : null;
  } catch {
    return null;
  }
}

export function saveSession(session: Session): void {
  sessionStorage.setItem(KEY, JSON.stringify(session));
}

export function clearSession(): void {
  sessionStorage.removeItem(KEY);
}
