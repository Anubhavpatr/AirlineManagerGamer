// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import {
  authHeaders,
  JSON_HEADERS,
  playerLoggedIn,
  problem,
  PROBLEM_HEADERS,
  useMockServer,
  webPact
} from "../../../shared/testing/pact/webPact";
import {
  getAirport,
  listContinents,
  listCountries,
  listCountryAirports,
  searchAirports,
  WORLD_ERRORS,
  type ContinentCode
} from "./worldApi";

/**
 * Consumer pact `web` -> `world-service` (ADR 0034): airport search, one airport, and the airport
 * browser (continents, countries, a country's airports with every market field). Errors: the two
 * the browser maps to words (`world.airport_not_found`, `world.continent_not_found`,
 * `world.country_not_found`).
 * The world data is reference data: the only state is the login (plus the airport the
 * service-to-service pacts already name).
 */
const { eachLike, integer, number, regex, string } = MatchersV3;
const pact = webPact("world-service");

const CONTINENT = regex("AF|AS|EU|NA|SA|OC", "AS");
const baseAirport = {
  iata: string("DXB"),
  name: string("Dubai International Airport"),
  city: string("Dubai"),
  countryCode: string("AE"),
  latitude: number(25.2528),
  longitude: number(55.3644),
  runwayMeters: integer(4447)
};
const marketAirport = {
  ...baseAirport,
  countryName: string("United Arab Emirates"),
  continent: CONTINENT,
  annualPassengers: integer(92000000),
  trafficStars: integer(5),
  taxPerFlight: integer(1840),
  runwayCategory: integer(9)
};

function get(state: string, description: string, path: string, query: Record<string, string> | null, body: unknown) {
  return pact
    .addInteraction()
    .given(state)
    .uponReceiving(description)
    .withRequest("GET", path, (b) => {
      if (query) b.query(query);
      b.headers(authHeaders());
    })
    .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(body));
}

describe("web -> world-service", () => {
  it("GET airports?q=", async () => {
    await get(playerLoggedIn(), "GET /api/world/airports?q=", "/api/world/airports", { q: "dub" }, eachLike(baseAirport, 1)).executeTest(
      async (server) => {
        useMockServer(server);
        const airports = await searchAirports("dub");
        expect(airports[0]).toMatchObject({ iata: "DXB", city: "Dubai", runwayMeters: 4447 });
      }
    );
  });

  it("GET airport", async () => {
    await get("airport DXB exists", "GET /api/world/airports/{iata}", "/api/world/airports/DXB", null, marketAirport).executeTest(
      async (server) => {
        useMockServer(server);
        const airport = await getAirport("DXB");
        expect(airport).toMatchObject({ iata: "DXB", countryName: "United Arab Emirates", continent: "AS", trafficStars: 5 });
      }
    );
  });

  it("GET airport: world.airport_not_found", async () => {
    await pact
      .addInteraction()
      .given("airport ZZZ does not exist")
      .uponReceiving("GET /api/world/airports/{iata}: world.airport_not_found")
      .withRequest("GET", "/api/world/airports/ZZZ", (b) => b.headers(authHeaders()))
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(WORLD_ERRORS.airportNotFound)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(getAirport("ZZZ")).rejects.toMatchObject({ status: 404, code: WORLD_ERRORS.airportNotFound });
      });
  });

  it("GET continents", async () => {
    await get(playerLoggedIn(), "GET /api/world/continents", "/api/world/continents", null,
      eachLike({ code: CONTINENT, name: string("Asia"), countries: integer(48), airports: integer(310) }, 1)
    ).executeTest(async (server) => {
      useMockServer(server);
      expect((await listContinents())[0]).toEqual({ code: "AS", name: "Asia", countries: 48, airports: 310 });
    });
  });

  it("GET countries of a continent", async () => {
    await get(playerLoggedIn(), "GET /api/world/continents/{code}/countries", "/api/world/continents/AS/countries", null,
      eachLike({ code: string("AE"), name: string("United Arab Emirates"), continent: CONTINENT, airports: integer(6) }, 1)
    ).executeTest(async (server) => {
      useMockServer(server);
      expect((await listCountries("AS"))[0]).toEqual({ code: "AE", name: "United Arab Emirates", continent: "AS", airports: 6 });
    });
  });

  it("GET airports of a country", async () => {
    await get(playerLoggedIn(), "GET /api/world/countries/{code}/airports", "/api/world/countries/AE/airports", null,
      eachLike(marketAirport, 1)
    ).executeTest(async (server) => {
      useMockServer(server);
      const airports = await listCountryAirports("AE");
      expect(airports[0]).toMatchObject({ iata: "DXB", taxPerFlight: 1840, runwayCategory: 9 });
    });
  });

  it("GET countries: world.continent_not_found", async () => {
    await pact
      .addInteraction()
      .given(playerLoggedIn())
      .uponReceiving("GET /api/world/continents/{code}/countries: world.continent_not_found")
      .withRequest("GET", "/api/world/continents/ZZ/countries", (b) => b.headers(authHeaders()))
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(WORLD_ERRORS.continentNotFound)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(listCountries("ZZ" as ContinentCode)).rejects.toMatchObject({ status: 404, code: WORLD_ERRORS.continentNotFound });
      });
  });

  it("GET country airports: world.country_not_found", async () => {
    await pact
      .addInteraction()
      .given(playerLoggedIn())
      .uponReceiving("GET /api/world/countries/{code}/airports: world.country_not_found")
      .withRequest("GET", "/api/world/countries/ZZ/airports", (b) => b.headers(authHeaders()))
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(WORLD_ERRORS.countryNotFound)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(listCountryAirports("ZZ")).rejects.toMatchObject({ status: 404, code: WORLD_ERRORS.countryNotFound });
      });
  });
});
