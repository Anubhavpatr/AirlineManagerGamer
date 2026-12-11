import { useState } from "react";
import { login, register } from "./api/client";

export default function App() {
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [status, setStatus] = useState<string>("");

  async function handleRegister() {
    setStatus("Registering...");
    try {
      const result = await register(username, email, password);
      setStatus(`Registered as ${result.username}. Token acquired.`);
    } catch (err) {
      setStatus(`Register failed: ${(err as Error).message}`);
    }
  }

  async function handleLogin() {
    setStatus("Logging in...");
    try {
      const result = await login(username, password);
      setStatus(`Logged in as ${result.username}. Token acquired.`);
    } catch (err) {
      setStatus(`Login failed: ${(err as Error).message}`);
    }
  }

  return (
    <main style={{ fontFamily: "sans-serif", maxWidth: 420, margin: "4rem auto" }}>
      <h1>Airline Manager</h1>
      <p>Foundation scaffold - verifies browser to frontend to gateway to auth-service to Postgres.</p>

      <div style={{ display: "flex", flexDirection: "column", gap: "0.5rem" }}>
        <input placeholder="username" value={username} onChange={(e) => setUsername(e.target.value)} />
        <input placeholder="email (for register)" value={email} onChange={(e) => setEmail(e.target.value)} />
        <input
          placeholder="password"
          type="password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        <div style={{ display: "flex", gap: "0.5rem" }}>
          <button onClick={handleRegister}>Register</button>
          <button onClick={handleLogin}>Login</button>
        </div>
      </div>

      <p data-testid="status">{status}</p>
    </main>
  );
}
