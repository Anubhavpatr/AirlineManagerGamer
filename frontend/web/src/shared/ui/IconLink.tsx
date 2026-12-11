import { Link } from "react-router-dom";
import { Badge } from "./Badge";

interface Props {
  icon: string;
  label: string;
  to: string;
  badge?: number;
  /** Small text under the label, e.g. a count. */
  caption?: string;
  /** Fuller wording of the caption for screen readers (falls back to the caption). */
  description?: string;
}

/** Looks like IconButton but navigates: a real link, so it opens in a new tab and reads as one. */
export function IconLink({ icon, label, to, badge = 0, caption, description }: Props) {
  const fullName = caption ? `${label}, ${description ?? caption}` : label;
  return (
    <Link to={to} className="icon-button" title={fullName} aria-label={caption ? fullName : undefined}>
      <span className="icon-button__icon" aria-hidden="true">
        {icon}
      </span>
      <span className="icon-button__label">{label}</span>
      {caption && (
        <span className="icon-button__caption" aria-hidden="true">
          {caption}
        </span>
      )}
      <Badge count={badge} />
    </Link>
  );
}
