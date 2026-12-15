import { formatAmount } from "../../../shared/lib/format";
import { Forecast } from "../api/operationsApi";
import { FORECAST_COLUMNS, FORECAST_KIND_LABELS, forecastDayLabel } from "../model/forecast";
import { signedAmount } from "../model/profit";

/**
 * The structural forecast (round 12, brief M-c): one row per day (yesterday, today, tomorrow and the
 * day a market loan taken today is judged on), five columns, the settled day marked "Actual". Props only.
 */
export function ForecastTable({ forecast }: { forecast: Forecast }) {
  if (forecast.gameDay === null || forecast.days.length === 0) {
    return (
      <p className="network__empty" data-testid="forecast-empty">
        No forecast yet: the game clock has not started a day for your airline.
      </p>
    );
  }
  return (
    <div className="loan-card__installments">
      <table className="demand-table forecast-table" data-testid="forecast-table">
        <caption>Structural forecast (cash per game day; estimates are indicative)</caption>
        <thead>
          <tr>
            <th scope="col">Day</th>
            {FORECAST_COLUMNS.map((c) => (
              <th key={c.key} scope="col">
                {c.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {forecast.days.map((day) => (
            <tr key={day.gameDay} data-kind={day.kind}>
              <th scope="row">
                {forecastDayLabel(day.gameDay, forecast.gameDay)}{" "}
                <span className={day.kind === "ACTUAL" ? "forecast-table__actual" : "field__hint"}>({FORECAST_KIND_LABELS[day.kind]})</span>
              </th>
              {FORECAST_COLUMNS.map((c) => (
                <td key={c.key}>{c.key === "structuralProfit" ? signedAmount(day[c.key]) : formatAmount(day[c.key])}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
