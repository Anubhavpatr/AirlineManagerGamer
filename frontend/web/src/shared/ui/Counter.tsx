import { formatAmount } from "../lib/format";

interface Props {
  label: string;
  icon: string;
  amount: number | null;
  prefix?: string;
  onAdd?: () => void;
}

/** One balance in a bar: icon, amount (or a dash while unknown) and an optional "+" button. */
export function Counter({ label, icon, amount, prefix = "", onAdd }: Props) {
  return (
    <div className="counter" aria-label={label} title={label}>
      <span className="counter__icon" aria-hidden="true">
        {icon}
      </span>
      <span className="counter__amount" data-testid={`counter-${label}`}>
        {amount === null ? "—" : `${prefix}${formatAmount(amount)}`}
      </span>
      <button type="button" className="counter__add" aria-label={`Get more ${label}`} disabled={!onAdd} onClick={onAdd}>
        +
      </button>
    </div>
  );
}
