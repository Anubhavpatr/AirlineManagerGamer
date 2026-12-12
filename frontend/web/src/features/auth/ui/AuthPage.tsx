import { FormEvent, useState } from "react";
import { isApiError } from "../../../shared/api/ApiError";
import { AuthResponse } from "../api/authApi";
import { useAuthentication } from "../model/useAuthentication";

interface Props {
  onAuthenticated: (result: AuthResponse) => void;
}

type Mode = "login" | "register";

export function AuthPage({ onAuthenticated }: Props) {
  const [mode, setMode] = useState<Mode>("login");
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const authentication = useAuthentication();
  const busy = authentication.isPending;
  const failure = authentication.error;
  const error = failure ? (isApiError(failure) ? failure.detail : "Something went wrong. Please try again.") : null;

  function submit(event: FormEvent) {
    event.preventDefault();
    const credentials = mode === "login" ? { mode, username, password } : { mode, username, email, password };
    authentication.mutate(credentials, { onSuccess: (result) => onAuthenticated(result) });
  }

  return (
    <main className="auth">
      <form className="auth__card" onSubmit={submit}>
        <h1 className="auth__title">Airline Manager</h1>
        <div className="auth__tabs" role="tablist">
          <button type="button" role="tab" aria-selected={mode === "login"} onClick={() => setMode("login")}>
            Log in
          </button>
          <button type="button" role="tab" aria-selected={mode === "register"} onClick={() => setMode("register")}>
            Register
          </button>
        </div>
        <label>
          Username
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required />
        </label>
        {mode === "register" && (
          <label>
            Email
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" required />
          </label>
        )}
        <label>
          Password
          <input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={mode === "login" ? "current-password" : "new-password"}
            required
          />
        </label>
        {error && (
          <p className="auth__error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" className="auth__submit" disabled={busy}>
          {busy ? "Please wait…" : mode === "login" ? "Log in" : "Create account"}
        </button>
      </form>
    </main>
  );
}
