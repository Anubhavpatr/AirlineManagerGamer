import { Fragment, ReactNode, useState } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { paths } from "../../../shared/routing/paths";
import { CargoRoute } from "../api/cargoApi";
import { demandBand } from "../model/rules";

interface Props {
  routes: CargoRoute[];
  /** The rate editor of one route, shown under its row while open. */
  renderEditor: (route: CargoRoute) => ReactNode;
}

/** The cargo market of every route; "Change rate" opens the route's editor under its row. Props only. */
export function CargoRoutes({ routes, renderEditor }: Props) {
  const [open, setOpen] = useState<string | null>(null);
  if (routes.length === 0) {
    return (
      <p className="network__empty">
        No routes yet. Open one on the <Link to={paths.network}>Network page</Link>: every route has a cargo market.
      </p>
    );
  }
  return (
    <div className="cargo-table">
      <table className="results-table">
        <caption className="visually-hidden">Cargo market per route</caption>
        <thead>
          <tr>
            <th scope="col">Route</th>
            <th scope="col">Distance band</th>
            <th scope="col">Demand each way</th>
            <th scope="col">Reference rate</th>
            <th scope="col">Rate</th>
            <th scope="col">Capacity each way</th>
            <th scope="col">Freighters</th>
            <th scope="col">
              <span className="visually-hidden">Change</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {routes.map((r) => {
            const expanded = open === r.routeId;
            const editorId = `cargo-editor-${r.routeId}`;
            return (
              <Fragment key={r.routeId}>
                <tr data-testid={`cargo-route-${r.routeId}`}>
                  <th scope="row">
                    {r.from} → {r.to}
                  </th>
                  <td>
                    {demandBand(r.distanceKm).label}
                    <span className="cargo-table__sub">{formatAmount(r.distanceKm)} km</span>
                  </td>
                  <td>{formatAmount(r.demandPerDay)} t a day</td>
                  <td>{formatAmount(r.referenceRate)}</td>
                  <td>
                    {formatAmount(r.rate)}
                    {r.nextRate !== null && <span className="cargo-table__sub">{formatAmount(r.nextRate)} from the next game day</span>}
                  </td>
                  <td>{formatAmount(r.capacityPerDay)} t a day</td>
                  <td>{r.freighters === 0 ? <Link to={paths.fleet}>None: assign one</Link> : formatAmount(r.freighters)}</td>
                  <td>
                    <button
                      type="button"
                      className="button button--secondary button--small"
                      aria-expanded={expanded}
                      aria-controls={expanded ? editorId : undefined}
                      aria-label={`${expanded ? "Hide" : "Change"} rate ${r.from} to ${r.to}`}
                      onClick={() => setOpen(expanded ? null : r.routeId)}
                    >
                      {expanded ? "Hide" : "Change rate"}
                    </button>
                  </td>
                </tr>
                {expanded && (
                  <tr id={editorId} className="results-table__lines">
                    <td colSpan={8}>{renderEditor(r)}</td>
                  </tr>
                )}
              </Fragment>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
