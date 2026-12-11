import { useCallback, useEffect, useState } from "react";
import { Navigate, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import { configureHttpClient } from "../shared/api/httpClient";
import { clearSession, loadSession, saveSession, Session } from "../shared/auth/session";
import { paths } from "../shared/routing/paths";
import { AuthPage } from "../features/auth/ui/AuthPage";
import { HomePage } from "../features/home/ui/HomePage";
import { RecentProfile } from "../features/home/model/recentProfile";
import { ProfilePage } from "../features/profile/ui/ProfilePage";

/**
 * App shell and auth guard. Without a session every path shows login/register; after logging in
 * the player lands on the path they asked for. With a session: Home, Profile, anything else → Home.
 */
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
  return (
    <Routes>
      <Route path={paths.home} element={<HomeRoute onLogout={logout} />} />
      <Route path={paths.profile} element={<ProfileRoute />} />
      <Route path="*" element={<Navigate to={paths.home} replace />} />
    </Routes>
  );
}

/** Navigation state Profile hands to Home after a save. */
interface HomeLocationState {
  recentProfile?: RecentProfile;
}

function HomeRoute({ onLogout }: { onLogout: () => void }) {
  const location = useLocation();
  const navigate = useNavigate();
  // Kept for the life of this page, so the optimistic name survives clearing the history entry.
  const [recentProfile] = useState(() => (location.state as HomeLocationState | null)?.recentProfile ?? null);

  useEffect(() => {
    // Drop the state from history so a later reload or Back does not resurrect stale values.
    if (location.state) navigate(location.pathname, { replace: true, state: null });
  }, [location.pathname, location.state, navigate]);

  return <HomePage onLogout={onLogout} recentProfile={recentProfile} />;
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
