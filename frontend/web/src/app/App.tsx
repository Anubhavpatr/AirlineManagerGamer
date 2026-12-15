import { useCallback, useEffect, useState } from "react";
import { Navigate, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import { configureHttpClient } from "../shared/api/httpClient";
import { clearSession, loadSession, saveSession, Session } from "../shared/auth/session";
import { paths } from "../shared/routing/paths";
import { AuthPage } from "../features/auth/ui/AuthPage";
import { HomePage } from "../features/home/ui/HomePage";
import { RecentProfile } from "../features/home/model/recentProfile";
import { RouteExpectation } from "../features/home/model/routeExpectation";
import { RouteChanges } from "../features/network/model/useNetwork";
import { NetworkPage } from "../features/network/ui/NetworkPage";
import { NewRoutePage } from "../features/network/ui/NewRoutePage";
import { HubsPage } from "../features/network/ui/HubsPage";
import { ProfilePage } from "../features/profile/ui/ProfilePage";
import { FleetPage } from "../features/fleet/ui/FleetPage";
import { OperationsPage } from "../features/operations/ui/OperationsPage";
import { ResearchPage } from "../features/research/ui/ResearchPage";
import { BankPage } from "../features/banking/ui/BankPage";
import { StandingPage } from "../features/progression/ui/StandingPage";
import { StaffPage } from "../features/staff/ui/StaffPage";
import { ServicesPage } from "../features/services/ui/ServicesPage";
import { CargoPage } from "../features/cargo/ui/CargoPage";

/**
 * App shell and auth guard. Without a session every path shows login/register; after logging in
 * the player lands on the path they asked for. With a session: Home, Profile, Network (+ /network/new), Hubs, Fleet, Operations, Research, Bank, Standing, Staff, Services, Cargo, anything else → Home.
 */
export default function App() {
  const [session, setSession] = useState<Session | null>(() => loadSession());
  const queryClient = useQueryClient();

  const logout = useCallback(() => {
    clearSession();
    setSession(null);
    queryClient.clear(); // the next player must never see this player's cached data
  }, [queryClient]);

  useEffect(() => {
    configureHttpClient({ token: () => loadSession()?.token ?? null, onUnauthorized: logout });
  }, [logout]);

  if (!session) {
    return (
      <AuthPage
        onAuthenticated={(result) => {
          const next = { token: result.token, username: result.username };
          queryClient.clear();
          saveSession(next);
          setSession(next);
        }}
      />
    );
  }
  return (
    <Routes>
      <Route path={paths.home} element={<HomeRoute onLogout={logout} />} />
      <Route path={paths.profile} element={<ProfileRoute />} />
      <Route path={paths.network} element={<NetworkRoute />} />
      <Route path={paths.newRoute} element={<NewRoutePage />} />
      <Route path={paths.hubs} element={<HubsPage />} />
      <Route path={paths.fleet} element={<FleetPage />} />
      <Route path={paths.operations} element={<OperationsPage />} />
      <Route path={paths.research} element={<ResearchPage />} />
      <Route path={paths.bank} element={<BankPage />} />
      <Route path={paths.standing} element={<StandingPage />} />
      <Route path={paths.staff} element={<StaffPage />} />
      <Route path={paths.services} element={<ServicesPage />} />
      <Route path={paths.cargo} element={<CargoPage />} />
      <Route path="*" element={<Navigate to={paths.home} replace />} />
    </Routes>
  );
}

/** Navigation state other pages hand to Home: a just-saved profile, or route changes to wait for. */
interface HomeLocationState {
  recentProfile?: RecentProfile;
  routeExpectation?: RouteExpectation;
}

function HomeRoute({ onLogout }: { onLogout: () => void }) {
  const location = useLocation();
  const navigate = useNavigate();
  // Kept for the life of this page, so the optimistic name survives clearing the history entry.
  const [recentProfile] = useState(() => (location.state as HomeLocationState | null)?.recentProfile ?? null);
  const [routeExpectation] = useState(() => (location.state as HomeLocationState | null)?.routeExpectation ?? null);

  useEffect(() => {
    // Drop the state from history so a later reload or Back does not resurrect stale values.
    if (location.state) navigate(location.pathname, { replace: true, state: null });
  }, [location.pathname, location.state, navigate]);

  return <HomePage onLogout={onLogout} recentProfile={recentProfile} routeExpectation={routeExpectation} />;
}

function ProfileRoute() {
  const navigate = useNavigate();
  return (
    <ProfilePage
      onSaved={(profile) => {
        const state: HomeLocationState = { recentProfile: { displayName: profile.displayName, avatarUrl: profile.avatarUrl } };
        navigate(paths.home, { state });
      }}
      onCancel={() => navigate(paths.home)}
    />
  );
}

/** A route opened and then closed in the same visit is expected to be gone. */
export function toRouteExpectation(changes: RouteChanges): RouteExpectation {
  return { present: changes.opened.filter((id) => !changes.closed.includes(id)), absent: changes.closed };
}

function NetworkRoute() {
  const navigate = useNavigate();
  return (
    <NetworkPage
      onNavigateHome={(changes) => {
        const state: HomeLocationState = { routeExpectation: toRouteExpectation(changes) };
        navigate(paths.home, { state });
      }}
    />
  );
}
