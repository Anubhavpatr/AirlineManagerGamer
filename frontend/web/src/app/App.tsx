import { useCallback, useEffect, useState } from "react";
import { configureHttpClient } from "../shared/api/httpClient";
import { clearSession, loadSession, saveSession, Session } from "../shared/auth/session";
import { AuthPage } from "../features/auth/ui/AuthPage";
import { HomePage } from "../features/home/ui/HomePage";

/** App shell and auth guard: the Home page only with a session, otherwise login/register. */
export default function App() {
  const [session, setSession] = useState<Session | null>(() => loadSession());

  const logout = useCallback(() => {
    clearSession();
    setSession(null);
  }, []);

  useEffect(() => {
    configureHttpClient({ token: () => loadSession()?.token ?? null, onUnauthorized: logout });
  }, [logout]);

  if (!session) {
    return (
      <AuthPage
        onAuthenticated={(result) => {
          const next = { token: result.token, username: result.username };
          saveSession(next);
          setSession(next);
        }}
      />
    );
  }
  return <HomePage onLogout={logout} />;
}
