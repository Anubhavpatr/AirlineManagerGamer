import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { PollTuning } from "../../../shared/query/usePollUntilSettled";
import { paths } from "../../../shared/routing/paths";
import { Dialog } from "../../../shared/ui/Dialog";
import { useWallet } from "../../wallet/model/useWallet";
import { ResearchItem, ResearchOverview } from "../api/researchApi";
import { errorMessage } from "../model/messages";
import { indexById } from "../model/prerequisites";
import { groupTree, researchStatusView, trackLabel } from "../model/status";
import { instantMs } from "../model/time";
import { useLab } from "../model/useLab";
import { RESEARCH_POLLS, ResearchPolls, useResearch } from "../model/useResearch";
import { LabPanel } from "./LabPanel";
import { ResearchCountdown } from "./ResearchCountdown";
import { ResearchItemCard } from "./ResearchItemCard";
import { StartResearchForm } from "./StartResearchForm";

interface Props {
  /** Polling tuning; tests shorten it. */
  polls?: ResearchPolls;
  labPoll?: PollTuning;
}

/** Why an AVAILABLE item cannot be started now, or null. */
export function startBlockedReason(item: Pick<ResearchItem, "cost">, overview: Pick<ResearchOverview, "active">, balance: number | null): string | null {
  if (overview.active) return "Another research is running. One research at a time.";
  if (balance !== null && item.cost > balance) return `Not enough research dollars: you have ${formatAmount(balance)} R$.`;
  return null;
}

function ActiveResearchCard({ overview, byId, slow, onRecheck }: { overview: ResearchOverview; byId: ReadonlyMap<string, ResearchItem>; slow: boolean; onRecheck: () => void }) {
  const active = overview.active;
  if (!active) return <p className="network__empty">No research is running. Start one below.</p>;
  const name = byId.get(active.researchId)?.name ?? active.researchId;
  const completesAt = instantMs(active.completesAt);
  const view = researchStatusView(active.status);
  return (
    <div className={`research-active research-item--${view.tone}`} data-testid="active-research">
      <div className="research-item__head">
        <h3 className="research-item__name">{name}</h3>
        <span className={`research-status research-status--${view.tone}`}>{view.label}</span>
      </div>
      {slow ? (
        <div className="route-card__note">
          <p>{active.status === "PAYMENT_PENDING" ? "Still processing. The payment is taking longer than usual." : "Still finishing. The research is taking longer than usual to complete."}</p>
          <button type="button" className="button button--secondary button--small" onClick={onRecheck}>
            Check again
          </button>
        </div>
      ) : active.status === "PAYMENT_PENDING" ? (
        <p className="route-card__note" role="status">
          <span className="spinner" aria-hidden="true" /> Paying for the research…
        </p>
      ) : completesAt !== null ? (
        <p className="route-card__note" role="timer">
          <ResearchCountdown completesAt={completesAt} />
        </p>
      ) : (
        <p className="route-card__note" role="status">
          <span className="spinner" aria-hidden="true" /> Completing…
        </p>
      )}
    </div>
  );
}

/**
 * Research and development: the daily budget, R$ balance, lab level and discounts; the active
 * research with its countdown; the tree by track and level with a confirmed Start; the Lab.
 * The page owns the hooks; the widgets only get props.
 */
export function ResearchPage({ polls = RESEARCH_POLLS, labPoll }: Props) {
  const research = useResearch(polls);
  const lab = useLab(labPoll);
  const wallet = useWallet();
  const balance = wallet?.researchPoints ?? null;
  const [confirming, setConfirming] = useState<ResearchItem | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    document.getElementById("research-title")?.focus();
  }, []);

  const overview = research.overview.status === "ready" ? research.overview.data : null;
  const byId = useMemo(() => indexById(overview?.items ?? []), [overview]);
  const tree = useMemo(() => groupTree(overview?.items ?? []), [overview]);

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="research-title" className="network__title" tabIndex={-1}>
        Research
      </h1>

      {research.overview.status === "loading" && (
        <p className="network__status" role="status">
          Loading the research tree…
        </p>
      )}
      {research.overview.status === "error" && (
        <div className="network__status">
          <p className="network__error" role="alert">
            {errorMessage(research.overview.error)}
          </p>
          <button type="button" className="button button--secondary button--small" onClick={research.overview.reload}>
            Try again
          </button>
        </div>
      )}

      {overview && (
        <>
          <section className="network__card" aria-labelledby="research-profile-title">
            <h2 id="research-profile-title" className="network__section-title">
              Your research
            </h2>
            <dl className="route-card__facts research-profile">
              <div>
                <dt>Research dollars</dt>
                <dd>{balance !== null ? `${formatAmount(balance)} R$` : "–"}</dd>
              </div>
              <div>
                <dt>Daily budget</dt>
                <dd>{formatAmount(overview.dailyBudget)} R$ a game day</dd>
              </div>
              <div>
                <dt>Lab level</dt>
                <dd>{overview.labLevel}</dd>
              </div>
              <div>
                <dt>Audit discount</dt>
                <dd>{overview.totals.auditDiscountPercent} %</dd>
              </div>
              <div>
                <dt>Simulation discount</dt>
                <dd>{overview.totals.simulationDiscountPercent} %</dd>
              </div>
            </dl>
            {notice && (
              <p className="fleet__notice" role="status">
                {notice}
              </p>
            )}
            <ActiveResearchCard overview={overview} byId={byId} slow={research.slow} onRecheck={research.recheck} />
          </section>

          {tree.map(({ track, levels }) => (
            <section key={track} className="network__card" aria-labelledby={`research-track-${track}`}>
              <h2 id={`research-track-${track}`} className="network__section-title">
                {trackLabel(track)}
              </h2>
              {levels.map(({ level, items }) => (
                <div key={level} className="research-level">
                  <h3 className="detail-section__title">Level {level}</h3>
                  <ul className="research-list" aria-label={`${trackLabel(track)}, level ${level}`}>
                    {items.map((item) => (
                      <ResearchItemCard
                        key={item.researchId}
                        item={item}
                        byId={byId}
                        blockedReason={startBlockedReason(item, overview, balance)}
                        onStart={(i) => {
                          setNotice(null);
                          setConfirming(i);
                        }}
                      />
                    ))}
                  </ul>
                </div>
              ))}
            </section>
          ))}
        </>
      )}

      <section className="network__card" aria-labelledby="research-lab-title">
        <h2 id="research-lab-title" className="network__section-title">
          Lab
        </h2>
        <p className="detail-section__hint">Turn research dollars you do not need into cash, once a game day. The rate changes every day.</p>
        <LabPanel lab={lab} balance={balance} />
      </section>

      {confirming && (
        <Dialog title={`Start ${confirming.name}`} onClose={() => setConfirming(null)}>
          <StartResearchForm
            item={confirming}
            balance={balance}
            onCancel={() => setConfirming(null)}
            onConfirm={async () => {
              const error = await research.start(confirming.researchId);
              if (error) return errorMessage(error);
              setNotice(`${confirming.name} started. Paying ${confirming.cost === 0 ? "nothing" : `${formatAmount(confirming.cost)} R$`}…`);
              setConfirming(null);
              return null;
            }}
          />
        </Dialog>
      )}
    </main>
  );
}
