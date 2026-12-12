import { useId } from "react";
import { formatAmount } from "../../../shared/lib/format";
import { ResearchItem } from "../api/researchApi";
import { effectsText } from "../model/effects";
import { prerequisiteText } from "../model/prerequisites";
import { researchStatusView } from "../model/status";
import { durationText } from "../model/time";

interface Props {
  item: ResearchItem;
  byId: ReadonlyMap<string, ResearchItem>;
  /** Why Start is disabled although the item is AVAILABLE (another research runs, not enough R$), or null. */
  blockedReason: string | null;
  onStart: (item: ResearchItem) => void;
}

export function costText(cost: number): string {
  return cost === 0 ? "Free" : `${formatAmount(cost)} R$`;
}

/** One research: state (word and colour), cost, duration, prerequisites by name, effects in words, Start. */
export function ResearchItemCard({ item, byId, blockedReason, onStart }: Props) {
  const id = useId();
  const view = researchStatusView(item.status);
  const canStart = item.status === "AVAILABLE" && blockedReason === null;
  return (
    <li className={`research-item research-item--${view.tone}`} data-testid={`research-${item.researchId}`}>
      <div className="research-item__head">
        <h4 className="research-item__name">{item.name}</h4>
        <span className={`research-status research-status--${view.tone}`}>{view.label}</span>
      </div>
      <p className="research-item__meta">
        {costText(item.cost)} · {durationText(item.durationSeconds)}
      </p>
      <p className="research-item__prereq">{prerequisiteText(item.prerequisites, byId)}</p>
      <ul className="research-item__effects" aria-label={`Effects of ${item.name}`}>
        {effectsText(item.effects).map((text) => (
          <li key={text}>{text}</li>
        ))}
      </ul>
      {item.status === "AVAILABLE" && (
        <div className="route-card__actions">
          <button
            type="button"
            className="button button--primary button--small"
            aria-label={`Start ${item.name}`}
            disabled={!canStart}
            aria-describedby={blockedReason ? `${id}-blocked` : undefined}
            onClick={() => onStart(item)}
          >
            Start
          </button>
          {blockedReason && (
            <p id={`${id}-blocked`} className="field__hint">
              {blockedReason}
            </p>
          )}
        </div>
      )}
    </li>
  );
}
