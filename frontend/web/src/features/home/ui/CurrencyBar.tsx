import { Counter } from "../../../shared/ui/Counter";
import { HomeDashboardV1 } from "../api/homeApi";

interface Props {
  wallet: HomeDashboardV1["wallet"];
}

/** The four balances. "+" buttons stay disabled until the Store exists. */
export function CurrencyBar({ wallet }: Props) {
  return (
    <section className="currency-bar" aria-label="Wallet">
      <Counter label="prestige" icon="◆" amount={wallet?.prestige ?? null} />
      <Counter label="credits" icon="Ⓒ" amount={wallet?.credits ?? null} />
      <Counter label="cash" icon="$" amount={wallet?.cash ?? null} />
      <Counter label="research points" icon="⚗" amount={wallet?.researchPoints ?? null} />
    </section>
  );
}
