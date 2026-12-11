# Decisions log: Agent 3 (frontend, branch feat/profile-page)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why.

## 1. Router library and version

- **Question:** How do we add client-side routing?
- **Options:** (a) react-router-dom v6 (as the task suggested); (b) react-router-dom v7 in
  declarative ("library") mode; (c) a hand-rolled router on `history.pushState`.
- **Chosen:** (b) react-router-dom `^7.18.7`, used only through `BrowserRouter`, `Routes`, `Route`,
  `Link`, `Navigate`, `useNavigate` and `useLocation`.
- **Why:** v6 was installed first, but `npm audit` flags every 6.x release with high-severity
  advisories that are fixed only in 7.18.x (GHSA-wrjc-x8rr-h8h6 open redirect via `Link` and
  `useNavigate`, GHSA-x8j4-g9rr-8j87 ReDoS in `matchPath`, and others). In declarative mode v7 has
  the same API as v6, so the code is identical. v7 needs React ≥ 18 and Node ≥ 20, and the
  Dockerfile already uses `node:20-alpine`. A hand-rolled router does not scale to the coming
  pages (fleet, network, ...).

## 2. Where the router lives

- **Question:** Should `App` create the router or be rendered inside one?
- **Options:** (a) `BrowserRouter` in `main.tsx`, `App` holds only `<Routes>`; (b) `BrowserRouter`
  inside `App`.
- **Chosen:** (a).
- **Why:** Tests wrap `App` in a `MemoryRouter` with an initial path to cover deep links, unknown
  paths and the guard. The auth guard stays in `App`, as the task requires.

## 3. Auth guard on deep links

- **Question:** What does a logged-out visit to `/profile` show, and where do you land after
  logging in?
- **Options:** (a) the login form at any path, then the requested page after login; (b) redirect
  to a `/login` route, then back to the requested path.
- **Chosen:** (a).
- **Why:** It keeps the existing guard (session state in `App`) unchanged and needs no login route
  or redirect parameter. Unknown paths with a session redirect to Home (`replace`).

## 4. Showing the new name on Home after a save

- **Question:** Home's read model lags a profile save by up to about 1 s. How does Home show the
  change?
- **Options:** (a) optimistic: Profile hands the saved profile to Home in navigation state, and
  Home overlays it on the dashboard; (b) poll the dashboard until the name changes; (c) do
  nothing and accept a stale name until the next load.
- **Chosen:** (a). The pure `withRecentProfile` lives in `features/home/model`, and `App` passes
  the state from the Profile route to the Home route, so neither feature imports the other.
  Home copies the state into component state, then clears it from history, so a reload or Back
  never brings back old values.
- **Why:** It is instant and needs no extra requests. ARCHITECTURE.md section 6 explicitly allows
  optimistic updates after a successful command. The overlay is the server's own response to
  the save, so it is the value the projection converges to.

## 5. Client-side validation rules

- **Question:** How closely should the form mirror the backend?
- **Options:** (a) mirror `DisplayName` and `AvatarUrl` exactly, with the same messages;
  (b) only the HTML `required`/`maxLength`/`type=url` attributes.
- **Chosen:** (a), in `features/profile/model/profileRules.ts`. Whitespace follows Java's
  `Character.isWhitespace`, so U+00A0 counts as a character, as it does on the server. Lengths
  are counted in UTF-16 units, like `String.length()`. The avatar must be https with an
  authority, and it may not contain characters that `java.net.URI` rejects. An empty avatar
  field is sent as `null`, which removes the avatar. `noValidate` turns off the browser's own
  `type=url` check so the backend's message is shown instead.
- **Why:** The task asks for the same rules and messages. The server stays the authority: if it
  still rejects a value, its `detail` and `code` appear under the field the code belongs to
  (`player.invalid_display_name`, `player.invalid_avatar_url`), and any other code appears at the
  form level.

## 6. Loading a profile that does not exist yet

- **Question:** `GET /api/players/me` answers `404 player.not_found` for a moment after
  registration. Do we retry?
- **Options:** (a) retry only that code, briefly (10 × 500 ms), then show a friendly error with
  Try again; (b) fail at once.
- **Chosen:** (a), in `useProfile`.
- **Why:** It follows how Home handles `home.not_ready`.

## 7. Save button and Cancel

- **Chosen:** Save is disabled while nothing has changed and while saving, and the inputs are
  disabled while saving. Cancel and "Back to Home" both go to Home without saving: "Back to Home"
  is a real link (`<a>`), Cancel is a form button.
- **Why:** It prevents empty `PUT`s (the backend publishes no event for an unchanged profile
  anyway) and double submits.

## 8. Shared UI extracted

- **Chosen:** `shared/ui/RankStars` (read-only stars, `role="img"` with an `aria-label`
  "Rank N"), `shared/lib/initials`, and `shared/routing/paths`, each used by both Home and
  Profile.
- **Why:** It avoids importing one feature from another and avoids copy-pasting.

## 9. nginx deep links

- **Question:** Does `/profile` survive a refresh in Docker?
- **Chosen:** No change needed. `frontend/web/nginx.conf` already has
  `try_files $uri /index.html;`, and Vite builds absolute `/assets/...` URLs, so a deep link
  loads the app shell.
