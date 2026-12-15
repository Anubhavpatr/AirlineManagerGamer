import { CARGO_CHARACTERISTICS, CargoOverview } from "../api/cargoApi";
import { CARGO_CHARACTERISTIC_HINTS, CARGO_CHARACTERISTIC_LABELS, characteristicEffectText, penaltyText } from "../model/rules";

const EFFECT_ON = { TRANSIT: "revenue", COVERAGE: "demand" } as const;

/** The two cargo characteristics (0..1,000) with their effect, and the passengers lost to specialised services. Props only. */
export function CargoSummary({ overview }: { overview: CargoOverview }) {
  const penalty = penaltyText(overview.passengerDemandPenaltyBp);
  return (
    <section className="network__card" aria-labelledby="cargo-characteristics-title">
      <h2 id="cargo-characteristics-title" className="network__section-title">
        Cargo characteristics
      </h2>
      <div className="services__list">
        {CARGO_CHARACTERISTICS.map((c) => {
          const value = overview.characteristics[c];
          const label = CARGO_CHARACTERISTIC_LABELS[c];
          const effect = `${characteristicEffectText(value)} ${EFFECT_ON[c]}`;
          return (
            <div key={c} data-testid={`cargo-${c}`}>
              <p className="cargo-characteristic">
                <span>{label}</span> <strong>{value}</strong> <span>{effect}</span>
              </p>
              <div
                className="rating-bar"
                role="meter"
                aria-label={label}
                aria-valuemin={0}
                aria-valuemax={1000}
                aria-valuenow={value}
                aria-valuetext={`${value} of 1,000: ${effect}`}
              >
                <span className="rating-bar__fill" style={{ width: `${value / 10}%` }} />
              </div>
              <p className="field__hint">{CARGO_CHARACTERISTIC_HINTS[c]}</p>
            </div>
          );
        })}
      </div>
      {penalty && (
        <p className="route-card__note route-card__note--bad" role="alert" data-testid="cargo-penalty">
          {penalty}
        </p>
      )}
    </section>
  );
}
