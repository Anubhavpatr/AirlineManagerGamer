const grouped = new Intl.NumberFormat("en-US", { maximumFractionDigits: 0 });

/** 51003523 → "51,003,523". Game currencies have no fractions. */
export function formatAmount(amount: number): string {
  return grouped.format(amount);
}

const compact = new Intl.NumberFormat("en-US", { notation: "compact", maximumFractionDigits: 1 });

/** 87000000 → "87M", 41250000 → "41.3M", 900000 → "900K". For large counts shown at a glance. */
export function formatCompact(amount: number): string {
  return compact.format(amount);
}
