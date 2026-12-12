import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { paths } from "../../../shared/routing/paths";
import { Bank } from "../api/bankingApi";
import { RateGauge, RateSparkline } from "./RateGauge";

interface Props {
  bank: Bank;
  /** The research's name when known, else its id. */
  researchName: string | null;
  selected: boolean;
  onSelect: () => void;
}

/** One bank: today's rate (gauge and 7-day sparkline), terms and limits; a locked bank names the research it needs. */
export function BankCard({ bank, researchName, selected, onSelect }: Props) {
  return (
    <li className={`bank-card${bank.unlocked ? "" : " bank-card--locked"}${selected ? " bank-card--selected" : ""}`} data-testid={`bank-${bank.bankId}`}>
      <div className="model-card__head">
        <h3 className="model-card__name">
          {!bank.unlocked && (
            <span className="lock" aria-hidden="true">
              🔒{" "}
            </span>
          )}
          {bank.name}
        </h3>
        {!bank.unlocked && <span className="research-status research-status--muted">Locked</span>}
      </div>
      <div className="bank-card__rates">
        <RateGauge rate={bank.rate} bankName={bank.name} />
        <RateSparkline rate={bank.rate} />
      </div>
      <dl className="route-card__facts">
        <div>
          <dt>Lends up to</dt>
          <dd>{formatAmount(bank.maxOutstanding)} cash</dd>
        </div>
        <div>
          <dt>Available now</dt>
          <dd>{bank.unlocked ? `${formatAmount(bank.availableToBorrow)} cash` : "–"}</dd>
        </div>
        <div>
          <dt>Terms</dt>
          <dd>{bank.termsWeeks.map((w) => `${w}`).join(", ")} weeks</dd>
        </div>
      </dl>
      {bank.unlocked ? (
        <div className="route-card__actions">
          <button type="button" className="button button--secondary button--small" aria-pressed={selected} onClick={onSelect}>
            {selected ? `Borrowing from ${bank.name}` : `Borrow from ${bank.name}`}
          </button>
        </div>
      ) : (
        <p className="bank-card__lock">
          Needs the research <Link to={paths.research}>{researchName ?? "in the research tree"}</Link>.
        </p>
      )}
    </li>
  );
}
