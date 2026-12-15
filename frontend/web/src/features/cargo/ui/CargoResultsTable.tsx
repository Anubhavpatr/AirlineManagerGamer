import { formatAmount } from "../../../shared/lib/format";
import { profitTone, signedAmount } from "../../operations/model/profit";
import { CargoDay } from "../api/cargoApi";
import { CARGO_DAY_STATUS_LABELS } from "../model/messages";

/** The last cargo days, newest first. Props only. */
export function CargoResultsTable({ results }: { results: CargoDay[] }) {
  if (results.length === 0) return <p className="network__empty">No cargo day has been settled yet. Results appear once a game day has ended.</p>;
  return (
    <>
      <div className="cargo-table">
        <table className="results-table">
          <caption className="visually-hidden">Cargo results, newest first</caption>
          <thead>
            <tr>
              <th scope="col">Game day</th>
              <th scope="col">Tonnes</th>
              <th scope="col">Revenue</th>
              <th scope="col">Flight costs</th>
              <th scope="col">Service costs</th>
              <th scope="col">Result</th>
              <th scope="col">Status</th>
            </tr>
          </thead>
          <tbody>
            {results.map((d) => (
              <tr key={d.gameDay} data-testid={`cargo-day-${d.gameDay}`}>
                <th scope="row">{d.gameDay}</th>
                <td>{formatAmount(d.tonnes)}</td>
                <td>{formatAmount(d.revenue)}</td>
                <td>{formatAmount(d.flightCosts)}</td>
                <td>{formatAmount(d.serviceCost)}</td>
                <td className={`profit profit--${profitTone(d.net)}`}>{signedAmount(d.net)}</td>
                <td>
                  <span className={`result-status result-status--${d.status.toLowerCase()}`}>{CARGO_DAY_STATUS_LABELS[d.status]}</span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="results-note">
        {results.some((d) => d.status === "UNPAID") && "Unpaid: you did not have the cash for that day's loss; it is not asked for again. "}
        Cargo does not count towards your structural profit, stars or ranking yet.
      </p>
    </>
  );
}
