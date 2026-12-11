import { HomeDashboardV1 } from "../api/homeApi";

interface Props {
  routes: HomeDashboardV1["routes"];
}

const SIZE = 360;
const R = 160;
const CENTER = { lat: 25, lon: 30 }; // Europe / Middle East / Africa in view
const rad = (deg: number) => (deg * Math.PI) / 180;

/** Orthographic projection; null when the point is on the far side of the globe. */
function project(lat: number, lon: number): { x: number; y: number } | null {
  const φ = rad(lat), λ = rad(lon), φ0 = rad(CENTER.lat), λ0 = rad(CENTER.lon);
  const cosc = Math.sin(φ0) * Math.sin(φ) + Math.cos(φ0) * Math.cos(φ) * Math.cos(λ - λ0);
  if (cosc < 0) return null;
  return {
    x: SIZE / 2 + R * Math.cos(φ) * Math.sin(λ - λ0),
    y: SIZE / 2 - R * (Math.cos(φ0) * Math.sin(φ) - Math.sin(φ0) * Math.cos(φ) * Math.cos(λ - λ0))
  };
}

function polyline(points: Array<{ x: number; y: number } | null>): string {
  return points
    .filter((p): p is { x: number; y: number } => p !== null)
    .map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`)
    .join(" ");
}

const graticule: string[] = [];
for (let lat = -60; lat <= 60; lat += 30) {
  graticule.push(polyline(Array.from({ length: 73 }, (_, i) => project(lat, -180 + i * 5))));
}
for (let lon = -180; lon < 180; lon += 30) {
  graticule.push(polyline(Array.from({ length: 37 }, (_, i) => project(-90 + i * 5, lon))));
}

export function RouteGlobe({ routes }: Props) {
  return (
    <section className="route-globe" aria-label="Route network">
      <svg viewBox={`0 0 ${SIZE} ${SIZE}`} role="img" aria-label={`${routes.length} routes`}>
        <defs>
          <radialGradient id="ocean" cx="40%" cy="35%" r="70%">
            <stop offset="0%" stopColor="#2b6a9e" />
            <stop offset="100%" stopColor="#0d2742" />
          </radialGradient>
        </defs>
        <circle cx={SIZE / 2} cy={SIZE / 2} r={R} fill="url(#ocean)" />
        {graticule.map((points, i) => (
          <polyline key={i} points={points} fill="none" stroke="rgba(255,255,255,0.12)" strokeWidth={0.8} />
        ))}
        {routes.map((route) => {
          const from = project(route.fromLat, route.fromLon);
          const to = project(route.toLat, route.toLon);
          if (!from || !to) return null;
          const mx = (from.x + to.x) / 2, my = (from.y + to.y) / 2 - 30;
          return (
            <path key={route.id} d={`M${from.x},${from.y} Q${mx},${my} ${to.x},${to.y}`} fill="none" stroke="#ffcf5a" strokeWidth={2} />
          );
        })}
      </svg>
      {routes.length === 0 && <p className="route-globe__empty">No routes yet</p>}
    </section>
  );
}
