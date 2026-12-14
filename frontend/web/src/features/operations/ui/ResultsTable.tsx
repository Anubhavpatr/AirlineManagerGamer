import { Fragment, useState } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { DailyResult } from "../api/operationsApi";
import { RESULT_STATUS_LABELS } from "../model/messages";
import { profitTone, signedAmount } from "../model/profit";

interface Props {
  results: DailyResult[];
  /** routeId → "DXB → LHR", for the lines; unknown routes show their id. */
  routeNames: ReadonlyMap<string, string>;
}

/** Round 9: the loan charges and structural profit columns appear once any day carries them (decision 14). */
export function hasStructuralFigures(results: ReadonlyArray<DailyResult>): boolean {
  return results.some((d) => d.loanCharges != null || d.structuralProfit != null);
}

/** Round 10: the payroll column appears once any day carries a payroll (brief B1, optional and nullable). */
export function hasPayroll(results: ReadonlyArray<DailyResult>): boolean {
  return results.some((d) => d.payroll != null);
}

/** How the structural profit is made, under the table (round 10 adds the payroll). */
export const STRUCTURAL_PROFIT_TEXT = "Structural profit is the day's revenue minus costs, loan charges and payroll. Its 7-day average sets your stars and ranking.";

const dash = (
  <>
    <span aria-hidden="true">—</span>
    <span className="visually-hidden">not known</span>
  </>
);

/** The last game days, newest first; each day opens to its per-route lines. Props only. */
export function ResultsTable({ results, routeNames }: Props) {
  const structural = hasStructuralFigures(results);
  const payroll = hasPayroll(results);
  const columns = 6 + (structural ? 2 : 0) + (payroll ? 1 : 0);
  const [open, setOpen] = useState<ReadonlySet<string>>(new Set());
  const toggle = (day: string) =>
    setOpen((o) => {
      const next = new Set(o);
      if (!next.delete(day)) next.add(day);
      return next;
    });

  if (results.length === 0) return <p className="network__empty">No game day has been settled yet. Results appear once a game day with flights has ended.</p>;

  return (
    <>
      <table className="results-table">
        <caption className="visually-hidden">Daily results, newest first</caption>
        <thead>
          <tr>
            <th scope="col">Game day</th>
            <th scope="col">Revenue</th>
            <th scope="col">Costs</th>
            <th scope="col">Profit</th>
            {structural && <th scope="col">Loan charges</th>}
            {payroll && <th scope="col">Payroll</th>}
            {structural && <th scope="col">Structural profit</th>}
            <th scope="col">Status</th>
            <th scope="col">
              <span className="visually-hidden">Routes</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {results.map((day) => {
            const expanded = open.has(day.gameDay);
            const linesId = `result-lines-${day.gameDay}`;
            return (
              <Fragment key={day.gameDay}>
                <tr data-testid={`result-${day.gameDay}`}>
                  <th scope="row">{day.gameDay}</th>
                  <td>{formatAmount(day.revenue)}</td>
                  <td>{formatAmount(day.costs)}</td>
                  <td className={`profit profit--${profitTone(day.profit)}`}>{signedAmount(day.profit)}</td>
                  {structural && <td>{day.loanCharges != null ? formatAmount(day.loanCharges) : dash}</td>}
                  {payroll && <td>{day.payroll != null ? formatAmount(day.payroll) : dash}</td>}
                  {structural && (
                    <td className={day.structuralProfit != null ? `profit profit--${profitTone(day.structuralProfit)}` : undefined}>
                      {day.structuralProfit != null ? signedAmount(day.structuralProfit) : dash}
                    </td>
                  )}
                  <td>
                    <span className={`result-status result-status--${day.status.toLowerCase().replace("_", "-")}`}>{RESULT_STATUS_LABELS[day.status]}</span>
                  </td>
                  <td>
                    <button
                      type="button"
                      className="button button--secondary button--small"
                      aria-expanded={expanded}
                      aria-controls={expanded ? linesId : undefined}
                      aria-label={`${expanded ? "Hide" : "Show"} routes of ${day.gameDay}`}
                      disabled={day.lines.length === 0}
                      onClick={() => toggle(day.gameDay)}
                    >
                      {expanded ? "Hide" : `Routes (${day.lines.length})`}
                    </button>
                  </td>
                </tr>
                {expanded && (
                  <tr id={linesId} className="results-table__lines">
                    <td colSpan={columns}>
                      <table className="demand-table">
                        <caption className="visually-hidden">Routes of {day.gameDay}</caption>
                        <thead>
                          <tr>
                            <th scope="col">Route</th>
                            <th scope="col">Passengers</th>
                            <th scope="col">Revenue</th>
                            <th scope="col">Costs</th>
                          </tr>
                        </thead>
                        <tbody>
                          {day.lines.map((line) => (
                            <tr key={line.routeId}>
                              <th scope="row">{routeNames.get(line.routeId) ?? line.routeId}</th>
                              <td>{formatAmount(line.passengers)}</td>
                              <td>{formatAmount(line.revenue)}</td>
                              <td>{formatAmount(line.costs)}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </td>
                  </tr>
                )}
              </Fragment>
            );
          })}
        </tbody>
      </table>
      {(structural || payroll) && <p className="results-note">{STRUCTURAL_PROFIT_TEXT}</p>}
    </>
  );
}
