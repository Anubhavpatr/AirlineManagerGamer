import { ReactElement, ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, renderHook, RenderHookOptions, RenderOptions } from "@testing-library/react";
import { createQueryClient } from "../query/queryClient";

/**
 * The one way tests render anything that reads server state: a fresh QueryClient per call (the
 * app's defaults with retries off, so a failure shows at once and no test sees another's cache).
 * Test-only (imported by *.test.ts(x) files, dropped from the bundle).
 */
export function createTestQueryClient(): QueryClient {
  return createQueryClient({ retry: false });
}

export function wrapperFor(client: QueryClient) {
  return function QueryWrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  };
}

export function renderWithClient(ui: ReactElement, { client = createTestQueryClient(), ...options }: Omit<RenderOptions, "wrapper"> & { client?: QueryClient } = {}) {
  return { client, ...render(ui, { ...options, wrapper: wrapperFor(client) }) };
}

export function renderHookWithClient<Result, Props>(
  hook: (props: Props) => Result,
  { client = createTestQueryClient(), ...options }: Omit<RenderHookOptions<Props>, "wrapper"> & { client?: QueryClient } = {}
) {
  return { client, ...renderHook(hook, { ...options, wrapper: wrapperFor(client) }) };
}
