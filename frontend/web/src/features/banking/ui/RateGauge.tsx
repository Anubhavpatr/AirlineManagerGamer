import { BankRate } from "../api/bankingApi";
import { formatRate, gaugePosition, rateLevel, sparklinePoints, trendText } from "../model/rates";

const W = 120;
const H = 32;

/** Today's rate between the bank's min and max, as a meter with the level in words. */
export function RateGauge({ rate, bankName }: { rate: BankRate; bankName: string }) {
  const position = gaugePosition(rate.currentBp, rate.minBp, rate.maxBp);
  return (
    <div className="rate-gauge">
      <div className="rate-gauge__head">
        <span className="rate-gauge__current">{formatRate(rate.currentBp)}</span>
        <span className="rate-gauge__level">{rateLevel(position)} today</span>
      </div>
      <div
        className="rate-gauge__track"
        role="meter"
        aria-label={`${bankName} rate today`}
        aria-valuemin={rate.minBp / 100}
        aria-valuemax={rate.maxBp / 100}
        aria-valuenow={rate.currentBp / 100}
        aria-valuetext={`${formatRate(rate.currentBp)}, between ${formatRate(rate.minBp)} and ${formatRate(rate.maxBp)}`}
      >
        <span className="rate-gauge__marker" style={{ left: `${position * 100}%` }} />
      </div>
      <div className="rate-gauge__bounds" aria-hidden="true">
        <span>{formatRate(rate.minBp)}</span>
        <span>{formatRate(rate.maxBp)}</span>
      </div>
    </div>
  );
}

/** The last 7 game days of the rate, scaled to the bank's band; the trend in words for screen readers. */
export function RateSparkline({ rate }: { rate: BankRate }) {
  const values = rate.last7DaysBp;
  const label = values.length
    ? `Rate over the last ${values.length} days, ${trendText(values)}: ${values.map(formatRate).join(", ")}`
    : "No rate history yet";
  return (
    <svg className="sparkline" width={W} height={H} viewBox={`-2 -2 ${W + 4} ${H + 4}`} role="img" aria-label={label}>
      <polyline points={sparklinePoints(values, rate.minBp, rate.maxBp, W, H)} fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round" />
    </svg>
  );
}
