import { Badge } from "./Badge";

interface Props {
  icon: string;
  label: string;
  badge?: number;
  disabled?: boolean;
  hint?: string;
  onClick?: () => void;
}

export function IconButton({ icon, label, badge = 0, disabled = false, hint, onClick }: Props) {
  return (
    <button type="button" className="icon-button" disabled={disabled} title={hint ?? label} onClick={onClick}>
      <span className="icon-button__icon" aria-hidden="true">
        {icon}
      </span>
      <span className="icon-button__label">{label}</span>
      <Badge count={badge} />
    </button>
  );
}
