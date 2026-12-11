import { useMemo } from "react";
import { HomeDashboardV1 } from "../api/homeApi";
import { airportsOf, arcPaths, centerFor, graticule, R, SIZE } from "./globeGeometry";

interface Props {
  routes: HomeDashboardV1["routes"];
}

const LISTED_IN_LABEL = 12;

function describe(routes: Props["routes"]): string {
  if (routes.length === 0) return "No routes";
  const names = routes.slice(0, LISTED_IN_LABEL).map((r) => `${r.from} to ${r.to}`);
  const more = routes.length > LISTED_IN_LABEL ? `, and ${routes.length - LISTED_IN_LABEL} more` : "";
  return `${routes.length} route${routes.length === 1 ? "" : "s"}: ${names.join(", ")}${more}`;
}

/**
 * The player's active routes as arcs on a globe turned to face the network. Airports are dots with
 * their IATA code; an arc whose end is on the far side runs to the horizon.
 */
export function RouteGlobe({ routes }: Props) {
  const { grid, arcs, airports } = useMemo(() => {
    const center = centerFor(routes);
    return {
      grid: graticule(center),
      arcs: routes.map((route) => ({ id: route.id, paths: arcPaths(route, center) })),
      airports: airportsOf(routes, center)
    };
  }, [routes]);

  return (
    <section className="route-globe" aria-label="Route network">
      <svg viewBox={`0 0 ${SIZE} ${SIZE}`} role="img" aria-label={describe(routes)}>
        <defs>
          <radialGradient id="ocean" cx="40%" cy="35%" r="70%">
            <stop offset="0%" stopColor="#2b6a9e" />
            <stop offset="100%" stopColor="#0d2742" />
          </radialGradient>
        </defs>
        <circle cx={SIZE / 2} cy={SIZE / 2} r={R} fill="url(#ocean)" />
        {grid.map((d, i) => (
          <path key={i} d={d} fill="none" stroke="rgba(255,255,255,0.12)" strokeWidth={0.8} />
        ))}
        {arcs.map(({ id, paths }) =>
          paths.map((d, i) => (
            <path key={`${id}-${i}`} data-route-id={id} d={d} fill="none" stroke="#ffcf5a" strokeWidth={2} strokeLinecap="round" />
          ))
        )}
        {airports.map(({ iata, at }) =>
          at ? (
            <g key={iata} data-airport={iata}>
              <circle cx={at.x} cy={at.y} r={3.2} fill="#ffffff" stroke="#ffcf5a" strokeWidth={1.5} />
              <text x={at.x + 5} y={at.y - 5} className="route-globe__label">
                {iata}
              </text>
            </g>
          ) : null
        )}
      </svg>
      {routes.length === 0 && <p className="route-globe__empty">No routes yet</p>}
    </section>
  );
}
