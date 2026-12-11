import { useEffect, useState } from "react";
import { HomeDashboardV1 } from "../api/homeApi";
import { formatGameTime, gameTimeAt } from "../model/gameClock";

interface Props {
  gameTime: HomeDashboardV1["gameTime"];
}

/** Ticks locally from gameTime.now × speed. Shows a placeholder until world-service exists. */
export function GameClock({ gameTime }: Props) {
  const [receivedAt] = useState(() => Date.now());
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    if (!gameTime) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [gameTime]);

  return (
    <section className="game-clock" aria-label="Game time" title={gameTime ? "Game time" : "Game time starts with the game world"}>
      {gameTime ? formatGameTime(gameTimeAt(gameTime.now, gameTime.speed, now - receivedAt)) : "--:-- ·  game world not started"}
    </section>
  );
}
