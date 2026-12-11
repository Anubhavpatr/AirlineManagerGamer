import { Link } from "react-router-dom";
import { Badge } from "./Badge";

interface Props {
  icon: string;
  label: string;
  to: string;
  badge?: number;
}

/** Looks like IconButton but navigates: a real link, so it opens in a new tab and reads as one. */
export function IconLink({ icon, label, to, badge = 0 }: Props) {
  return (
    <Link to={to} className="icon-button" title={label}>
      <span className="icon-button__icon" aria-hidden="true">
        {icon}
      </span>
      <span className="icon-button__label">{label}</span>
      <Badge count={badge} />
    </Link>
  );
}
