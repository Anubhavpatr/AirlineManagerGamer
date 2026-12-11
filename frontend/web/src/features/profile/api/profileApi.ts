import { request } from "../../../shared/api/httpClient";

/**
 * Mirrors player-service's PlayerResponse (GET /api/players/me, PUT /api/players/me/profile).
 * Versioned with the backend: change both together.
 */
export interface PlayerProfile {
  id: string;
  displayName: string;
  /** Absolute https URL, or null when the player has no avatar. */
  avatarUrl: string | null;
  rank: number;
  /** ISO-8601 instant. */
  createdAt: string;
}

/** Mirrors UpdateProfileRequest: a full replacement, `avatarUrl: null` removes the avatar. */
export interface UpdateProfileRequest {
  displayName: string;
  avatarUrl: string | null;
}

/** Stable error codes from player-service's ProblemDetail responses. */
export const PROFILE_ERRORS = {
  notFound: "player.not_found",
  invalidDisplayName: "player.invalid_display_name",
  invalidAvatarUrl: "player.invalid_avatar_url",
  invalidRequest: "request.invalid"
} as const;

/** Errors are thrown as ApiError (status, code, detail) by the http client. */
export function getMyProfile(): Promise<PlayerProfile> {
  return request<PlayerProfile>("GET", "/players/me");
}

export function updateMyProfile(body: UpdateProfileRequest): Promise<PlayerProfile> {
  return request<PlayerProfile>("PUT", "/players/me/profile", body);
}
