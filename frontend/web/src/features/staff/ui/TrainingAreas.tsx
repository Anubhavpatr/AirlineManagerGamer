import { CHARACTERISTICS } from "../../operations/api/operationsApi";
import { CHARACTERISTIC_LABELS } from "../../operations/model/characteristics";
import { Gauge, TrainingOverview } from "../api/staffApi";
import { AREA_LABELS, gaugeProgress, gaugeText } from "../model/training";

/** One gauge: the units of the gauge filling now out of its size, full gauges and points; a meter with its text alternative. */
function GaugeBar({ gauge }: { gauge: Gauge }) {
  const label = CHARACTERISTIC_LABELS[gauge.characteristic];
  const { full, filling, size } = gaugeProgress(gauge);
  return (
    <li className="training-gauge" data-testid={`gauge-${gauge.characteristic}`}>
      <div className="training-gauge__head">
        <span>{label}</span>
        <span className="training-gauge__points">
          {gauge.points} pt{gauge.points === 1 ? "" : "s"}
          {full > 0 ? ` · ${full} full` : ""}
        </span>
      </div>
      <div className="training-gauge__track" role="meter" aria-label={`${label} gauge`} aria-valuemin={0} aria-valuemax={size} aria-valuenow={filling} aria-valuetext={gaugeText(label, gauge)}>
        <span className="training-gauge__fill" style={{ width: `${(filling / size) * 100}%` }} />
      </div>
      <span className="training-gauge__units" aria-hidden="true">
        {filling} / {size}
      </span>
    </li>
  );
}

/**
 * The four training areas (brief T-b, T-d): each with its three characteristics, the entry and
 * professional counts and the three gauges; then today's points per characteristic. Props only.
 */
export function TrainingAreas({ training }: { training: TrainingOverview }) {
  return (
    <div className="training">
      <ul className="training__areas" aria-label="Training areas">
        {training.areas.map((a) => (
          <li key={a.area} className="training-area" data-testid={`area-${a.area}`}>
            <h3 className="training-area__name">{AREA_LABELS[a.area]}</h3>
            <p className="training-area__touches">Raises {a.characteristics.map((c) => CHARACTERISTIC_LABELS[c]).join(", ")}</p>
            <dl className="training-area__counts">
              <div>
                <dt>Entry level</dt>
                <dd>{a.entry}</dd>
              </div>
              <div>
                <dt>Professionals</dt>
                <dd>{a.professional}</dd>
              </div>
            </dl>
            <ul className="training-area__gauges" aria-label={`${AREA_LABELS[a.area]} gauges`}>
              {a.gauges.map((g) => (
                <GaugeBar key={g.characteristic} gauge={g} />
              ))}
            </ul>
          </li>
        ))}
      </ul>
      <table className="demand-table" data-testid="training-points">
        <caption>Points from training (at most 150 each)</caption>
        <thead>
          <tr>
            <th scope="col">Characteristic</th>
            <th scope="col">Points</th>
          </tr>
        </thead>
        <tbody>
          {CHARACTERISTICS.map((c) => (
            <tr key={c}>
              <th scope="row">{CHARACTERISTIC_LABELS[c]}</th>
              <td>{training.points[c]}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="field__hint">
        Each entry-level worker adds a unit to the first gauge of the area; professionals fill all three (the third at half rate). Every full gauge gives 10 points to its
        characteristic. Retiring trained staff lowers the points.
      </p>
    </div>
  );
}
