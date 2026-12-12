import { afterEach, describe, expect, it, vi } from "vitest";
import { act, waitFor } from "@testing-library/react";
import { ApiError } from "../../../shared/api/ApiError";
import { renderHookWithClient } from "../../../shared/testing/render";
import * as worldApi from "../api/worldApi";
import { CONTINENTS, EU_COUNTRIES, LHR } from "../testing/fixtures";
import { useAirportBrowser } from "./useAirportBrowser";

afterEach(() => vi.restoreAllMocks());

describe("useAirportBrowser", () => {
  it("loads each step once and serves it from the cache when the player comes back", async () => {
    vi.spyOn(worldApi, "listContinents").mockResolvedValue(CONTINENTS);
    const countries = vi.spyOn(worldApi, "listCountries").mockResolvedValue(EU_COUNTRIES);
    const airports = vi.spyOn(worldApi, "listCountryAirports").mockResolvedValue([LHR]);
    const { result } = renderHookWithClient(() => useAirportBrowser());
    await waitFor(() => expect(result.current.continents.status).toBe("ready"));

    act(() => result.current.openContinent(CONTINENTS[1]!));
    await waitFor(() => expect(result.current.countries).toEqual({ status: "ready", data: EU_COUNTRIES }));
    act(() => result.current.openCountry(EU_COUNTRIES[1]!));
    await waitFor(() => expect(result.current.airports).toEqual({ status: "ready", data: [LHR] }));

    act(() => result.current.back("continents"));
    act(() => result.current.openContinent(CONTINENTS[1]!));
    act(() => result.current.openCountry(EU_COUNTRIES[1]!));
    expect(result.current.airports.status).toBe("ready"); // no loading flash: cached reference data
    expect(countries).toHaveBeenCalledOnce();
    expect(airports).toHaveBeenCalledOnce();
  });

  it("shows a failed step in plain words and retries only what failed", async () => {
    const continents = vi.spyOn(worldApi, "listContinents").mockResolvedValue(CONTINENTS);
    const countries = vi.spyOn(worldApi, "listCountries").mockRejectedValueOnce(new ApiError(404, "world.continent_not_found", "x")).mockResolvedValue(EU_COUNTRIES);
    const { result } = renderHookWithClient(() => useAirportBrowser());
    await waitFor(() => expect(result.current.continents.status).toBe("ready"));

    act(() => result.current.openContinent(CONTINENTS[1]!));
    await waitFor(() => expect(result.current.countries).toEqual({ status: "error", message: "This continent is not part of the game world." }));
    act(() => result.current.retry());
    await waitFor(() => expect(result.current.countries.status).toBe("ready"));
    expect(countries).toHaveBeenCalledTimes(2);
    expect(continents).toHaveBeenCalledOnce();
  });
});
