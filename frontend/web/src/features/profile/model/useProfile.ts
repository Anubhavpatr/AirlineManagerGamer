import { useCallback } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, isApiError, toApiError } from "../../../shared/api/ApiError";
import { retryDelay, STALE_TIME, useRetryRule } from "../../../shared/query/queryClient";
import { homeKeys } from "../../home/model/queryKeys";
import { getMyProfile, PlayerProfile, PROFILE_ERRORS, updateMyProfile, UpdateProfileRequest } from "../api/profileApi";
import { profileKeys } from "./queryKeys";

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

const NOT_READY_MESSAGE = "Your player profile is not ready yet. Please try again in a moment.";

/**
 * The Profile page's one data source: the caller's profile (retried while `player.not_found`,
 * the player is created from an event after registration) and saving changes to it.
 */
export function useProfile({ attempts = 10, delayMs = 500 }: UseProfileOptions = {}): UseProfile {
  const queryClient = useQueryClient();
  const notFound = (error: unknown) => isApiError(error, PROFILE_ERRORS.notFound);
  const retry = useRetryRule((failureCount, error) => (notFound(error) ? failureCount < attempts - 1 : undefined));

  const query = useQuery({
    queryKey: profileKeys.me(),
    queryFn: getMyProfile,
    staleTime: STALE_TIME.profile,
    retry,
    retryDelay: (attempt, error) => (notFound(error) ? delayMs : retryDelay(attempt))
  });

  const mutation = useMutation({
    mutationFn: (body: UpdateProfileRequest) => updateMyProfile(body),
    onSuccess: (saved) => {
      queryClient.setQueryData(profileKeys.me(), saved);
      void queryClient.invalidateQueries({ queryKey: homeKeys.all }); // the dashboard shows the name
    }
  });
  const { mutateAsync } = mutation;

  const save = useCallback(
    async (body: UpdateProfileRequest): Promise<PlayerProfile | null> => {
      try {
        return await mutateAsync(body);
      } catch {
        return null; // the rejection is in saveError
      }
    },
    [mutateAsync]
  );

  const { refetch } = query;
  const reload = useCallback(() => void refetch(), [refetch]);

  let state: ProfileState;
  if (query.data) state = { status: "ready", profile: query.data };
  else if (query.isPending || query.isFetching) state = { status: "loading" };
  else state = { status: "error", message: notFound(query.error) ? NOT_READY_MESSAGE : toApiError(query.error, "Could not load your profile.").detail };

  return {
    state,
    saving: mutation.isPending,
    saveError: mutation.error ? toApiError(mutation.error, "Could not save your profile.") : null,
    save,
    reload
  };
}
