import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { HomeOperations } from "../api/homeApi";
import { dailyProfitView } from "../model/dailyProfit";

interface Props {
  operations: HomeOperations | null | undefined;
}

/** The last game day's profit, green or red, with an "unpaid" warning; links to Operations. Hidden until the first result. */
export function DailyProfitChip({ operations }: Props) {
  const view = dailyProfitView(operations);
  if (!view) return null;
  return (
    <Link to={paths.operations} className={`profit-chip profit-chip--${view.tone}`} aria-label={view.label} title={view.label} data-testid="daily-profit">
      <span className="profit-chip__caption" aria-hidden="true">
        Day
      </span>
      <span className="profit-chip__amount" aria-hidden="true">
        {view.text}
      </span>
      {view.unpaid && (
        <span className="profit-chip__warning" aria-hidden="true">
          ⚠ Unpaid
        </span>
      )}
    </Link>
  );
}
