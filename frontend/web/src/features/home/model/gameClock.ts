/**
 * Game time runs `speed` times faster than wall-clock time. The server sends the game time at
 * response time; the clock ticks locally from there.
 */
export function gameTimeAt(serverNowIso: string, speed: number, elapsedRealMs: number): Date {
  return new Date(Date.parse(serverNowIso) + elapsedRealMs * speed);
}

/** "05:26 AM Sun 09/12/2066" (UTC, the game world's clock). */
export function formatGameTime(date: Date): string {
  const time = date.toLocaleTimeString("en-US", { hour: "2-digit", minute: "2-digit", hour12: true, timeZone: "UTC" });
  const weekday = date.toLocaleDateString("en-US", { weekday: "short", timeZone: "UTC" });
  const day = String(date.getUTCDate()).padStart(2, "0");
  const month = String(date.getUTCMonth() + 1).padStart(2, "0");
  return `${time} ${weekday} ${day}/${month}/${date.getUTCFullYear()}`;
}
