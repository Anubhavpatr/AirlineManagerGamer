import { formatAmount } from "../../../shared/lib/format";
import { Managers } from "../api/staffApi";
import { coverageText, managersWarning } from "../model/training";

interface Props {
  managers: Managers;
  permanentWorkers: number;
}

/** Managers (brief T-e): how many, the workers they cover, the daily saving, and the over-ratio surcharge as a warning. Props only. */
export function ManagersPanel({ managers, permanentWorkers }: Props) {
  const warning = managersWarning(managers, permanentWorkers);
  return (
    <div className="staff-panel" data-testid="managers">
      <dl className="route-card__facts">
        <div>
          <dt>Managers</dt>
          <dd>{formatAmount(managers.managers)}</dd>
        </div>
        <div>
          <dt>Coverage</dt>
          <dd>{coverageText(managers, permanentWorkers)}</dd>
        </div>
        <div>
          <dt>Saving per day</dt>
          <dd>{formatAmount(managers.savingPerDay)} cash</dd>
        </div>
      </dl>
      {warning && (
        <p className="route-card__note route-card__note--bad" role="alert" data-testid="managers-warning">
          {warning}
        </p>
      )}
      <p className="field__hint">
        Each manager covers up to {formatAmount(managers.coverPerManager)} permanent workers, and every covered worker costs less each day. Managers are trained from
        professionals.
        {managers.managers === 0 ? " You have no managers yet." : ""}
      </p>
    </div>
  );
}
