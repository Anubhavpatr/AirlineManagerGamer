/**
 * Client-side copy of player-service's value-object rules (DisplayName, AvatarUrl), so the form
 * can explain a mistake before sending it. The server stays the authority: if it still rejects
 * a value, its error code is shown.
 */
export const DISPLAY_NAME_MIN = 3;
export const DISPLAY_NAME_MAX = 50;
export const AVATAR_URL_MAX = 500;

/**
 * Java's Character.isWhitespace, which String.strip() and isBlank() use. Unlike JavaScript's
 * trim(), it does not count no-break spaces (U+00A0, U+2007, U+202F) as whitespace.
 */
const JAVA_WHITESPACE = "\\t\\n\\u000B\\f\\r\\u001C-\\u001F \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000";
const LEADING_OR_TRAILING = new RegExp(`^[${JAVA_WHITESPACE}]|[${JAVA_WHITESPACE}]$`);
const ONLY_WHITESPACE = new RegExp(`^[${JAVA_WHITESPACE}]*$`);
/** Characters java.net.URI rejects that the WHATWG URL parser would quietly encode. */
const NOT_IN_URI = /[\s"<>\\^`{|}]/;
/** Scheme followed by an authority: `https:///x` has no host for java.net.URI. */
const HTTPS_WITH_AUTHORITY = /^https:\/\/[^/?#]/i;

/** Mirrors DisplayName. Returns the error message, or null when valid. */
export function validateDisplayName(value: string): string | null {
  if (ONLY_WHITESPACE.test(value)) return "Display name is required";
  if (LEADING_OR_TRAILING.test(value)) return "Display name must not start or end with whitespace";
  if (value.length < DISPLAY_NAME_MIN || value.length > DISPLAY_NAME_MAX) {
    return `Display name must be between ${DISPLAY_NAME_MIN} and ${DISPLAY_NAME_MAX} characters`;
  }
  return null;
}

/**
 * Mirrors AvatarUrl for the form field: an empty field means "no avatar" (sent as null), so it is
 * valid here even though the value object itself rejects blank strings.
 */
export function validateAvatarUrl(value: string): string | null {
  if (value === "") return null;
  if (ONLY_WHITESPACE.test(value)) return "Avatar URL must not be blank";
  if (value.length > AVATAR_URL_MAX) return `Avatar URL must be at most ${AVATAR_URL_MAX} characters`;
  if (!isHttpsUrl(value)) return "Avatar URL must be an absolute https URL";
  return null;
}

function isHttpsUrl(value: string): boolean {
  if (NOT_IN_URI.test(value) || !HTTPS_WITH_AUTHORITY.test(value)) return false;
  try {
    const url = new URL(value);
    return url.protocol === "https:" && url.hostname !== "";
  } catch {
    return false;
  }
}

/** The form's avatar field as the API expects it: empty means remove the avatar. */
export function avatarUrlForRequest(value: string): string | null {
  return value === "" ? null : value;
}
