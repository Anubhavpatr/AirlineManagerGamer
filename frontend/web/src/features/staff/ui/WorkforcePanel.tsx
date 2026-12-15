import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { paths } from "../../../shared/routing/paths";
import { Staff } from "../api/staffApi";
import { levelTotals } from "../model/training";
import { agencyShareOfPayroll, formatShare, perksText, savedPerDayIfAllPermanent } from "../model/workforce";

interface Props {
  staff: Staff;
}

/** The workforce at a glance: jobs by asset kind, agency / permanent / idle, the payroll and what hiring would save. Props only. */
export function WorkforcePanel({ staff }: Props) {
  const wages = staff.wages ?? null;
  const saving = savedPerDayIfAllPermanent(staff.agencyWorkers, wages);
  const share = agencyShareOfPayroll(staff.agencyWorkers, staff.dailyPayroll, wages);
  const levels = staff.levels ? levelTotals(staff.levels) : null;
  return (
    <div className="staff-panel">
      <dl className="route-card__facts" data-testid="staff-counts">
        <div>
          <dt>Jobs</dt>
          <dd>{formatAmount(staff.jobs)}</dd>
        </div>
        <div>
          <dt>Agency workers</dt>
          <dd>{formatAmount(staff.agencyWorkers)}</dd>
        </div>
        <div>
          <dt>Permanent staff</dt>
          <dd>{formatAmount(staff.permanentWorkers)}</dd>
        </div>
        <div>
          <dt>Idle staff</dt>
          <dd>{formatAmount(staff.idleWorkers)}</dd>
        </div>
        <div>
          <dt>Daily payroll</dt>
          <dd>{formatAmount(staff.dailyPayroll)} cash</dd>
        </div>
      </dl>

      {levels && (
        <dl className="route-card__facts staff-panel__levels" aria-label="Permanent staff by level" data-testid="staff-levels">
          <div>
            <dt>Recruits</dt>
            <dd>{formatAmount(levels.recruits)}</dd>
          </div>
          <div>
            <dt>Entry level</dt>
            <dd>{formatAmount(levels.entry)}</dd>
          </div>
          <div>
            <dt>Professionals</dt>
            <dd>{formatAmount(levels.professional)}</dd>
          </div>
          <div>
            <dt>Managers</dt>
            <dd>{formatAmount(levels.managers)}</dd>
          </div>
        </dl>
      )}

      <ul className="staff-panel__notes" data-testid="staff-payroll">
        {share !== null && staff.dailyPayroll > 0 && <li>Agency workers cost {formatShare(share)} of the payroll.</li>}
        {saving !== null && (
          <li>
            Saved per day if all were permanent: <strong>{formatAmount(saving)} cash</strong>
          </li>
        )}
        {wages && (
          <li>
            Wages per worker and game day: agency {formatAmount(wages.agencyPerDay)} cash, permanent {formatAmount(wages.permanentPerDay)} cash. Hiring one permanently costs{" "}
            {formatAmount(wages.hiringCost)} cash once.
          </li>
        )}
        {wages && wages.entryPerDay !== undefined && wages.professionalPerDay !== undefined && wages.managerPerDay !== undefined && (
          <li>
            Trained staff earn more: entry level {formatAmount(wages.entryPerDay)} cash, professional {formatAmount(wages.professionalPerDay)} cash, manager{" "}
            {formatAmount(wages.managerPerDay)} cash per day.
          </li>
        )}
        {staff.perks && (
          <li data-testid="staff-perks">
            Research perks: {perksText(staff.perks) ?? "none yet."} <Link to={paths.research}>Staff research</Link>
          </li>
        )}
        {staff.idleWorkers > 0 && <li>Idle staff have no asset to work on but are still paid. Retire them, or open a route or buy an aircraft.</li>}
      </ul>

      {staff.byAsset && (
        <table className="demand-table" data-testid="staff-by-asset">
          <caption>Jobs by asset kind</caption>
          <thead>
            <tr>
              <th scope="col">Asset</th>
              <th scope="col">Jobs</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <th scope="row">Hubs</th>
              <td>{formatAmount(staff.byAsset.hubs)}</td>
            </tr>
            <tr>
              <th scope="row">Routes</th>
              <td>{formatAmount(staff.byAsset.routes)}</td>
            </tr>
            <tr>
              <th scope="row">Aircraft</th>
              <td>{formatAmount(staff.byAsset.aircraft)}</td>
            </tr>
          </tbody>
        </table>
      )}
    </div>
  );
}
