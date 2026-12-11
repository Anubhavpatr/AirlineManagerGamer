import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, isApiError } from "../../../shared/api/ApiError";
import { getMyProfile, PlayerProfile, PROFILE_ERRORS, updateMyProfile, UpdateProfileRequest } from "../api/profileApi";

export type ProfileState =
  | { status: "loading" }
  | { status: "ready"; profile: PlayerProfile }
  | { status: "error"; message: string };

export interface UseProfileOptions {
  /** Attempts while the player does not exist yet (created asynchronously after registration). */
  attempts?: number;
  delayMs?: number;
}

export interface UseProfile {
  state: ProfileState;
  saving: boolean;
  /** The server's rejection of the last save, if any. Cleared by the next save. */
  saveError: ApiError | null;
  /** Sends the full replacement. Resolves to the saved profile, or null if the server rejected it. */
  save: (request: UpdateProfileRequest) => Promise<PlayerProfile | null>;
  reload: () => void;
}

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

async function loadProfile(attempts: number, delayMs: number, cancelled: () => boolean): Promise<PlayerProfile> {
  for (let attempt = 1; ; attempt++) {
    try {
      return await getMyProfile();
    } catch (e) {
      if (!isApiError(e, PROFILE_ERRORS.notFound) || attempt >= attempts || cancelled()) throw e;
    }
    await sleep(delayMs);
  }
}

function toError(e: unknown, fallback: string): ApiError {
  return e instanceof ApiError ? e : new ApiError(0, "client.unexpected", fallback);
}

/** The Profile page's one data source: loads the caller's profile and saves changes to it. */
export function useProfile({ attempts = 10, delayMs = 500 }: UseProfileOptions = {}): UseProfile {
  const [state, setState] = useState<ProfileState>({ status: "loading" });
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<ApiError | null>(null);
  const [generation, setGeneration] = useState(0);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    let cancelled = false;
    setState({ status: "loading" });
    loadProfile(attempts, delayMs, () => cancelled)
      .then((profile) => !cancelled && setState({ status: "ready", profile }))
      .catch((e: unknown) => {
        if (cancelled) return;
        const message = isApiError(e, PROFILE_ERRORS.notFound)
          ? "Your player profile is not ready yet. Please try again in a moment."
          : toError(e, "Could not load your profile.").detail;
        setState({ status: "error", message });
      });
    return () => {
      cancelled = true;
    };
  }, [attempts, delayMs, generation]);

  const save = useCallback(async (body: UpdateProfileRequest): Promise<PlayerProfile | null> => {
    setSaving(true);
    setSaveError(null);
    try {
      const profile = await updateMyProfile(body);
      if (mounted.current) setState({ status: "ready", profile });
      return profile;
    } catch (e) {
      if (mounted.current) setSaveError(toError(e, "Could not save your profile."));
      return null;
    } finally {
      if (mounted.current) setSaving(false);
    }
  }, []);

  const reload = useCallback(() => setGeneration((g) => g + 1), []);

  return { state, saving, saveError, save, reload };
}
