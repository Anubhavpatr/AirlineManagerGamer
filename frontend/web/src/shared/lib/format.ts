const grouped = new Intl.NumberFormat("en-US", { maximumFractionDigits: 0 });

/** 51003523 → "51,003,523". Game currencies have no fractions. */
export function formatAmount(amount: number): string {
  return grouped.format(amount);
}
