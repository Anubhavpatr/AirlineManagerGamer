import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { PollTuning } from "../../../shared/query/usePollUntilSettled";
import { paths } from "../../../shared/routing/paths";
import { formatAmount } from "../../../shared/lib/format";
import { errorMessage } from "../model/messages";
import { trainingStatusText, trainingTone } from "../model/training";
import { useStaff } from "../model/useStaff";
import { useTraining } from "../model/useTraining";
import { hasNoStaff, hiringStatusText, hiringTone } from "../model/workforce";
import { HireForm } from "./HireForm";
import { ManagersPanel } from "./ManagersPanel";
import { RetireForm } from "./RetireForm";
import { TrainForm } from "./TrainForm";
import { TrainingAreas } from "./TrainingAreas";
import { WorkforcePanel } from "./WorkforcePanel";

interface Props {
  /** Polling tuning for a pending hiring; tests shorten it. */
  pollOptions?: PollTuning;
}

/**
 * Staff: the workforce by asset kind, agency / permanent / idle and the payroll; hiring agency
 * workers permanently (paid through the wallet, polled until it settles) and retiring idle staff.
 * Round 12: training by area (gauges, train form polled until it settles) and the managers panel.
 * The page owns the hook; the widgets only get props.
 */
export function StaffPage({ pollOptions }: Props) {
  const staff = useStaff(pollOptions);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    document.getElementById("staff-title")?.focus();
  }, []);

  const data = staff.state.status === "ready" ? staff.state.staff : null;
  const hiring = staff.hiring;
  const training = useTraining(data?.training?.pending ?? null, pollOptions);
  const followedTraining = training.training;

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="staff-title" className="network__title" tabIndex={-1}>
        Staff
      </h1>

      {notice && (
        <p className="fleet__notice" role="status">
          {notice}
        </p>
      )}

      <section className="network__card" aria-labelledby="staff-workforce-title">
        <h2 id="staff-workforce-title" className="network__section-title">
          Workforce
        </h2>
        {staff.state.status === "loading" && (
          <p className="network__status" role="status">
            Loading your staff…
          </p>
        )}
        {staff.state.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(staff.state.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={staff.state.reload}>
              Try again
            </button>
          </div>
        )}
        {data && hasNoStaff(data) && (
          <div className="network__empty" data-testid="staff-empty">
            <p>No staff yet. Every hub, route and aircraft brings agency workers with it: bigger aircraft bring more.</p>
            <p>
              Start with a <Link to={paths.hubs}>hub</Link>, then open a <Link to={paths.network}>route</Link> and buy an <Link to={paths.fleet}>aircraft</Link>. You can then hire your
              agency workers permanently to lower the daily payroll.
            </p>
          </div>
        )}
        {data && !hasNoStaff(data) && <WorkforcePanel staff={data} />}
      </section>

      {data && !hasNoStaff(data) && (
        <>
          <section className="network__card" aria-labelledby="staff-hire-title">
            <h2 id="staff-hire-title" className="network__section-title">
              Hire agency workers permanently
            </h2>
            <p className="detail-section__hint">Agency workers are expensive. Hiring them permanently costs once and lowers the payroll every day.</p>
            {hiring && (
              <div className="staff-hiring" data-testid="hiring-status">
                {hiring.slow ? (
                  <div className="route-card__note">
                    <p>Still processing. The payment for {formatAmount(hiring.hiring.workers)} workers is taking longer than usual.</p>
                    <button type="button" className="button button--secondary button--small" onClick={staff.recheck}>
                      Check again
                    </button>
                  </div>
                ) : (
                  <p
                    className={`route-card__note${hiringTone(hiring.hiring.status) === "bad" ? " route-card__note--bad" : ""}`}
                    role={hiringTone(hiring.hiring.status) === "bad" ? "alert" : "status"}
                    data-status={hiring.hiring.status}
                  >
                    {hiring.hiring.status === "PAYMENT_PENDING" && <span className="spinner" aria-hidden="true" />} {hiringStatusText(hiring.hiring)}
                  </p>
                )}
              </div>
            )}
            <HireForm
              agencyWorkers={data.agencyWorkers}
              wages={data.wages ?? null}
              busy={staff.hiringBusy}
              onHire={async (workers) => {
                setNotice(null);
                const error = await staff.hire(workers);
                return error ? errorMessage(error) : null;
              }}
            />
          </section>

          {data.training && (
            <section className="network__card" aria-labelledby="staff-training-title">
              <h2 id="staff-training-title" className="network__section-title">
                Training
              </h2>
              <p className="detail-section__hint">Trained staff raise your characteristics: recruits train to entry level, entry level to professional, professionals to manager.</p>
              {followedTraining && (
                <div className="staff-hiring" data-testid="training-status">
                  {followedTraining.slow ? (
                    <div className="route-card__note">
                      <p>Still processing. The payment for the training of {formatAmount(followedTraining.training.workers)} workers is taking longer than usual.</p>
                      <button type="button" className="button button--secondary button--small" onClick={training.recheck}>
                        Check again
                      </button>
                    </div>
                  ) : (
                    <p
                      className={`route-card__note${trainingTone(followedTraining.training.status) === "bad" ? " route-card__note--bad" : ""}`}
                      role={trainingTone(followedTraining.training.status) === "bad" ? "alert" : "status"}
                      data-status={followedTraining.training.status}
                    >
                      {followedTraining.training.status === "PAYMENT_PENDING" && <span className="spinner" aria-hidden="true" />} {trainingStatusText(followedTraining.training)}
                    </p>
                  )}
                </div>
              )}
              <TrainingAreas training={data.training} />
              <TrainForm
                levels={data.levels ?? null}
                wages={data.wages ?? null}
                busy={training.busy}
                onTrain={async (request) => {
                  setNotice(null);
                  const error = await training.train(request);
                  return error ? errorMessage(error) : null;
                }}
              />
            </section>
          )}

          {data.managers && (
            <section className="network__card" aria-labelledby="staff-managers-title">
              <h2 id="staff-managers-title" className="network__section-title">
                Managers
              </h2>
              <ManagersPanel managers={data.managers} permanentWorkers={data.permanentWorkers} />
            </section>
          )}

          <section className="network__card" aria-labelledby="staff-retire-title">
            <h2 id="staff-retire-title" className="network__section-title">
              Retire idle staff
            </h2>
            <RetireForm
              idleWorkers={data.idleWorkers}
              wages={data.wages ?? null}
              busy={staff.retiring}
              onRetire={async (workers) => {
                setNotice(null);
                const error = await staff.retire(workers);
                if (error) return errorMessage(error);
                setNotice(`${formatAmount(workers)} idle worker${workers === 1 ? "" : "s"} retired.`);
                return null;
              }}
            />
          </section>
        </>
      )}
    </main>
  );
}
