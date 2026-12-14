import { RecentProfile, withRecentProfile } from "../model/recentProfile";
import { RouteExpectation } from "../model/routeExpectation";
import { useHomeDashboard } from "../model/useHomeDashboard";
import { ActionDock } from "./ActionDock";
import { CrisisCard } from "./CrisisCard";
import { CurrencyBar } from "./CurrencyBar";
import { DailyProfitChip } from "./DailyProfitChip";
import { FirstHubCallToAction } from "./FirstHubCallToAction";
import { GameClock } from "./GameClock";
import { PlayerBadge } from "./PlayerBadge";
import { RouteGlobe } from "./RouteGlobe";
import { StandingWidget } from "./StandingWidget";

interface Props {
  onLogout: () => void;
  /** A profile saved moments ago, shown until the read model catches up. */
  recentProfile?: RecentProfile | null;
  /** Route changes made moments ago; Home reloads until its read model shows them. */
  routeExpectation?: RouteExpectation | null;
}

/** Layout only: identical for every account, only the data differs. */
export function HomePage({ onLogout, recentProfile = null, routeExpectation = null }: Props) {
  const home = useHomeDashboard(routeExpectation);

  if (home.status === "loading") {
    return (
      <main className="home home--centered">
        <p className="home__status">Preparing your airline…</p>
      </main>
    );
  }
  if (home.status === "error") {
    return (
      <main className="home home--centered">
        <p className="home__status" role="alert">
          {home.message}
        </p>
        <button type="button" onClick={home.reload}>
          Try again
        </button>
      </main>
    );
  }

  const dashboard = withRecentProfile(home.dashboard, recentProfile);
  return (
    <main className="home">
      <header className="home__top">
        <PlayerBadge player={dashboard.player} airline={dashboard.airline} />
        <GameClock gameTime={dashboard.gameTime} />
        <div className="home__top-right">
          <DailyProfitChip operations={dashboard.operations} />
          <CurrencyBar wallet={dashboard.wallet} />
          <button type="button" className="home__logout" onClick={onLogout}>
            Log out
          </button>
        </div>
      </header>
      <StandingWidget standing={dashboard.standing} lastSevenDays={dashboard.operations?.lastSevenDays} />
      <CrisisCard standing={dashboard.standing} />
      <div className="home__stage">
        <RouteGlobe routes={dashboard.routes} />
        <FirstHubCallToAction hubs={dashboard.hubs} />
      </div>
      <ActionDock badges={dashboard.badges} fleet={dashboard.fleet ?? null} />
    </main>
  );
}
