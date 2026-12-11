# ADR 0007: Frontend routing and the Profile page

- Status: accepted
- Date: 2026-12-11

## Purpose

The web app gets real navigation and its first page besides Home: Profile, where a player
changes their display name and avatar through the existing player-service API
(`GET /api/players/me`, `PUT /api/players/me/profile`). No backend changes.

## Decisions

1. **React Router v7, declarative mode.** `react-router-dom ^7.18.7` with `BrowserRouter`
   (in `main.tsx`), `Routes`, `Link`, `Navigate`. v6 was rejected because its releases carry
   high-severity advisories that are fixed only in 7.18.x. Framework mode (data loaders, SSR) is
   not used: only `features/*/api` talks HTTP.
2. **Routes.** `/` is Home, `/profile` is Profile, and any other path redirects to `/`. Paths live
   in `shared/routing/paths.ts`. The auth guard stays in `App`: without a session every path
   shows login/register, and after login the player stays on the path they asked for.
   nginx serves `index.html` for unknown paths (`try_files $uri /index.html`), so deep links
   survive a refresh.
3. **`features/profile` follows the Home slice.** It has `api/profileApi.ts` (types mirror
   `PlayerResponse` and `UpdateProfileRequest`; errors are `ApiError` with the ProblemDetail
   `code`), `model/profileRules.ts` (a client copy of the `DisplayName` and `AvatarUrl` rules and
   messages), `model/useProfile.ts` (load with a short retry on `player.not_found`, then save)
   and `ui/ProfilePage.tsx`.
4. **Validation: client first, server authoritative.** The form shows the backend's own message
   before sending. If the server still rejects a value, its `detail` and stable `code` appear
   under the field the code belongs to, and any other error appears for the whole form. An empty
   avatar field is sent as `null`, which removes the avatar (full replacement).
5. **Optimistic Home after a save.** The Home read model is eventually consistent (< 1 s). After a
   successful `PUT`, Profile navigates to Home with the saved profile in navigation state, and
   Home overlays it on the dashboard (`withRecentProfile`). `App` carries the state between the
   two routes, so the features stay independent. The state is dropped from history once read.
6. **Navigation entry points.** The Home `PlayerBadge` is a link to `/profile`. Profile has a
   "Back to Home" link, Cancel, and Save (which returns to Home on success). ActionDock buttons
   stay disabled until their contexts exist.
7. **Accessibility.** Every input has a `<label for>`. Hints and errors are linked with
   `aria-describedby`, invalid fields get `aria-invalid`, and errors are announced
   (`role="alert"`). Focus moves to the page heading on open and to the first invalid field on a
   rejected submit. All interactive elements show a `:focus-visible` outline. Rank is read-only
   stars with the accessible name "Rank N".

## Consequences

- A new page means: a path in `paths.ts`, a `<Route>` in `App`, and a `features/<page>` slice.
  Cross-page hand-offs (like the optimistic profile) go through `App`, not feature-to-feature
  imports.
- When `PlayerResponse` or the `DisplayName`/`AvatarUrl` rules change, update
  `profileApi.ts` and `profileRules.ts` together with the backend.
- Upgrading React Router later stays a minor-version change as long as only declarative APIs
  are used.
