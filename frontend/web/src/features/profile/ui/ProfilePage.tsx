import { FormEvent, useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { ApiError } from "../../../shared/api/ApiError";
import { initials } from "../../../shared/lib/initials";
import { paths } from "../../../shared/routing/paths";
import { RankStars } from "../../../shared/ui/RankStars";
import { PlayerProfile, PROFILE_ERRORS, UpdateProfileRequest } from "../api/profileApi";
import { avatarUrlForRequest, DISPLAY_NAME_MAX, validateAvatarUrl, validateDisplayName } from "../model/profileRules";
import { useProfile, UseProfileOptions } from "../model/useProfile";

interface Props {
  /** Called with the server's copy after a successful save. */
  onSaved: (profile: PlayerProfile) => void;
  onCancel: () => void;
  /** Retry tuning for the load; tests shorten it. */
  loadOptions?: UseProfileOptions;
}

/** View and edit the player's display name and avatar. Rank is shown, never edited here. */
export function ProfilePage({ onSaved, onCancel, loadOptions }: Props) {
  const { state, saving, saveError, save, reload } = useProfile(loadOptions);

  return (
    <main className="profile">
      <nav className="profile__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="profile__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <section className="profile__card" aria-labelledby="profile-title">
        <h1 id="profile-title" className="profile__title" tabIndex={-1}>
          Your profile
        </h1>
        {state.status === "loading" && (
          <p className="profile__status" role="status">
            Loading your profile…
          </p>
        )}
        {state.status === "error" && (
          <div className="profile__status">
            <p role="alert">{state.message}</p>
            <button type="button" className="button button--secondary" onClick={reload}>
              Try again
            </button>
          </div>
        )}
        {state.status === "ready" && (
          <ProfileForm
            // A fresh form per loaded profile, so the fields start from the server's values.
            key={state.profile.id}
            profile={state.profile}
            saving={saving}
            saveError={saveError}
            onSubmit={async (request) => {
              const saved = await save(request);
              if (saved) onSaved(saved);
            }}
            onCancel={onCancel}
          />
        )}
      </section>
    </main>
  );
}

type Field = "displayName" | "avatarUrl";

const SERVER_FIELD: Record<string, Field> = {
  [PROFILE_ERRORS.invalidDisplayName]: "displayName",
  [PROFILE_ERRORS.invalidAvatarUrl]: "avatarUrl"
};

interface FormProps {
  profile: PlayerProfile;
  saving: boolean;
  saveError: ApiError | null;
  onSubmit: (request: UpdateProfileRequest) => Promise<void>;
  onCancel: () => void;
}

function ProfileForm({ profile, saving, saveError, onSubmit, onCancel }: FormProps) {
  const [displayName, setDisplayName] = useState(profile.displayName);
  const [avatarUrl, setAvatarUrl] = useState(profile.avatarUrl ?? "");
  const [touched, setTouched] = useState<Record<Field, boolean>>({ displayName: false, avatarUrl: false });
  const [submitted, setSubmitted] = useState(false);
  /** The server error stays until the player edits a field again. */
  const [serverError, setServerError] = useState<ApiError | null>(null);
  const nameInput = useRef<HTMLInputElement>(null);
  const avatarInput = useRef<HTMLInputElement>(null);

  useEffect(() => setServerError(saveError), [saveError]);
  useEffect(() => {
    document.getElementById("profile-title")?.focus();
  }, []);

  const nameError = validateDisplayName(displayName);
  const avatarError = validateAvatarUrl(avatarUrl);
  const serverField = serverError ? SERVER_FIELD[serverError.code] : undefined;
  const unchanged = displayName === profile.displayName && avatarUrlForRequest(avatarUrl) === profile.avatarUrl;

  function shownError(field: Field, clientError: string | null): { message: string; code?: string } | null {
    if ((touched[field] || submitted) && clientError) return { message: clientError };
    if (serverField === field && serverError) return { message: serverError.detail, code: serverError.code };
    return null;
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSubmitted(true);
    if (nameError) return nameInput.current?.focus();
    if (avatarError) return avatarInput.current?.focus();
    await onSubmit({ displayName, avatarUrl: avatarUrlForRequest(avatarUrl) });
  }

  function edit(field: Field, value: string) {
    setServerError(null);
    if (field === "displayName") setDisplayName(value);
    else setAvatarUrl(value);
  }

  const name = shownError("displayName", nameError);
  const avatar = shownError("avatarUrl", avatarError);
  const formError = serverError && !serverField ? serverError : null;

  return (
    <form className="profile__form" onSubmit={submit} noValidate aria-busy={saving}>
      <div className="profile__identity">
        <AvatarPreview url={avatarError ? null : avatarUrlForRequest(avatarUrl)} name={displayName} />
        <div>
          <div className="profile__rank-label">
            Rank
          </div>
          <RankStars rank={profile.rank} className="rank-stars rank-stars--large" />
          <p className="profile__hint">Rank is earned in the game and cannot be edited.</p>
        </div>
      </div>

      <div className="field">
        <label htmlFor="profile-display-name">Display name</label>
        <input
          ref={nameInput}
          id="profile-display-name"
          name="displayName"
          value={displayName}
          onChange={(e) => edit("displayName", e.target.value)}
          onBlur={() => setTouched((t) => ({ ...t, displayName: true }))}
          autoComplete="nickname"
          aria-invalid={name !== null}
          aria-describedby={`profile-display-name-hint${name ? " profile-display-name-error" : ""}`}
          disabled={saving}
        />
        <p id="profile-display-name-hint" className="field__hint">
          3–{DISPLAY_NAME_MAX} characters, no spaces at the start or end. {displayName.length}/{DISPLAY_NAME_MAX}
        </p>
        {name && <FieldError id="profile-display-name-error" {...name} />}
      </div>

      <div className="field">
        <label htmlFor="profile-avatar-url">Avatar URL</label>
        <input
          ref={avatarInput}
          id="profile-avatar-url"
          name="avatarUrl"
          type="url"
          inputMode="url"
          placeholder="https://…"
          value={avatarUrl}
          onChange={(e) => edit("avatarUrl", e.target.value)}
          onBlur={() => setTouched((t) => ({ ...t, avatarUrl: true }))}
          aria-invalid={avatar !== null}
          aria-describedby={`profile-avatar-url-hint${avatar ? " profile-avatar-url-error" : ""}`}
          disabled={saving}
        />
        <p id="profile-avatar-url-hint" className="field__hint">
          An https image link. Leave empty to remove your avatar.
        </p>
        {avatar && <FieldError id="profile-avatar-url-error" {...avatar} />}
      </div>

      {formError && (
        <p className="profile__error" role="alert">
          {formError.detail} <code className="error-code">{formError.code}</code>
        </p>
      )}

      <div className="profile__actions">
        <button type="button" className="button button--secondary" onClick={onCancel} disabled={saving}>
          Cancel
        </button>
        <button type="submit" className="button button--primary" disabled={saving || unchanged}>
          {saving ? "Saving…" : "Save"}
        </button>
      </div>
    </form>
  );
}

function FieldError({ id, message, code }: { id: string; message: string; code?: string }) {
  return (
    <p id={id} className="field__error" role="alert">
      {message}
      {code && (
        <>
          {" "}
          <code className="error-code">{code}</code>
        </>
      )}
    </p>
  );
}

/** Shows the avatar as it will appear, or initials when there is none or it fails to load. */
function AvatarPreview({ url, name }: { url: string | null; name: string }) {
  const [broken, setBroken] = useState(false);
  useEffect(() => setBroken(false), [url]);

  const showImage = url !== null && !broken;
  return (
    <figure className="profile__avatar-figure">
      <div className="profile__avatar" data-testid="avatar-preview">
        {showImage ? <img src={url} alt="Avatar preview" onError={() => setBroken(true)} /> : <span aria-hidden="true">{initials(name) || "?"}</span>}
      </div>
      <figcaption className="profile__hint">{url && broken ? "This image could not be loaded." : "Preview"}</figcaption>
    </figure>
  );
}
