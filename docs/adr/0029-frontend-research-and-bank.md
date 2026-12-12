# ADR 0029: Frontend research, Lab, bank loans, locked aircraft and discounted studies

- Status: accepted
- Date: 2026-12-13
- Builds on: ADR 0010 (polling rule), ADR 0013 / 0022 (frontend fleet, delivery countdown), ADR 0024
  (frontend operations), the round 8 brief (`docs/next/round-8-research-loans-brief.md`, the
  Frontend rule, section D, the HTTP API tables of sections A and B, section C items 1 and 2).
  Backend: ADR 0026 (research), 0027 (banking), 0028 (upstream changes).
- Decision log: `docs/decisions/agent-resui.md`.

## Purpose

Round 8 adds the long-term loop: a daily research budget in research dollars (R$), a research tree
that unlocks aircraft, banks and cheaper studies, a Lab that turns spare R$ into cash, and bank
loans. The web app gets `/research` and `/bank`, locked models in the fleet catalogue and the
research discount on study fees. It was built against the frozen API shapes while
research-service, banking-service and the fleet / operations changes were written, with every api
module mocked in tests.

## Decisions

1. **Three new slices, same shape as the others.**
   - `features/wallet`: `GET /api/wallets/me` (`WalletSchema`), `walletKeys`, `useWallet`, and
     `invalidateWallet(queryClient)`, which invalidates `walletKeys.all` and `homeKeys.all` (Home's
     currency bar carries the same balances). Every write that moves money calls it.
   - `features/research`: `researchApi.ts` (overview, one item, start 202, Lab terms, conversion
     202 and read), `researchKeys` / `researchMutations`, rules, `useResearch`, `useLab`,
     `useResearchNames`, `ResearchPage` and its widgets.
   - `features/banking`: `bankingApi.ts` (banks, quote, loan 202, loans, one loan, repayment 202,
     shorten 200), `bankingKeys` / `bankingMutations`, rules, `useBanks`, `useLoanQuote`,
     `useLoans`, `useLoanDetail`, `BankPage` and its widgets.
2. **Contract tolerance (round 7 lesson).** Every field the brief does not freeze field by field is
   `.nullable().optional()`; lists default to `[]`. Research and loan statuses are enums of the
   frozen states. Effect kinds, Lab conversion statuses and installment statuses are strings,
   because the brief either requires ignoring unknown values (effects) or names only some of them
   (decision log 3, 4, 7).
3. **Rules are plain, tested functions.**
   - Research: `researchStatusView` (LOCKED grey, AVAILABLE gold, PAYMENT_PENDING blue,
     IN_PROGRESS orange, DONE green, the label always in words), `groupTree` (General, Aircraft,
     then others; levels ascending), `prerequisiteText` (by name; only the missing ones when some
     are missing), `effectText`, `durationText`, `researchCountdownText`, `researchPhase`,
     `expectedCash = floor(rp × ratePerMille / 1000)`, `labDraftError`.
   - Banking: `formatRate`, `gaugePosition`, `rateLevel`, `sparklinePoints` (scaled to the bank's
     min..max), `loanDraftError`, `shortenedWeeklyPayment = ceil(remaining / (weeksLeft − weeks))`
     (backend rule, at least one week left), `weeklyPaymentAfterRepayment`, `isLoanSettled`.
   - Fleet: `lockedModelText` (one sentence for the disabled button and `fleet.model_locked`).
   - Operations: `feeView` (discount shown only when `discountPercent > 0` and `baseCost` known).
   - `messages.ts` per slice words every `research.*` and `banking.*` code of the brief.
4. **Polling only through `usePollUntilSettled`.**
   - Active research: `payment` phase polled with `DEFAULT_POLL` until it leaves
     PAYMENT_PENDING; `countdown` phase reads nothing (a local 1 s clock; one `useWakeAt` re-render
     at `completesAt`); `completion` phase polled every 3 s, give up after 2 min, until DONE. Reads
     update the overview; a settled research re-reads the tree and invalidates the wallet.
   - Lab conversion: seeded from the 202, polled until COMPLETED or CANCELLED; wallet invalidated on
     the 202 and on settle, Lab terms re-read on settle.
   - Loans: a new loan until it is no longer PENDING_DISBURSEMENT; a repayment until
     `paymentPending` is false (or, without the flag, `remaining` changed or CLOSED). Loans found
     PENDING_DISBURSEMENT on load are polled. On settle the loan list, its detail, the banks and the
     wallet are invalidated. Poll keys are apart from list keys.
   - "Still processing" with **Check again** after the timeout, as everywhere else.
5. **Live quote.** The loan draft is debounced 400 ms (`shared/lib/useDebouncedValue`, a timer) and
   keys a `useQuery` per (bank, principal, term) with `STALE_TIME.quote`. Invalid drafts are never
   quoted; an answer for an older draft is never shown.
6. **`/research`.** Profile (R$ balance from the wallet, daily budget, lab level, audit and
   simulation discount totals), the active research card (status, countdown with `role="timer"`
   and a spoken label, or "Still processing"), the tree by track and level (status, cost, duration,
   prerequisites by name, effects), Start through a confirm dialog (cost, duration, effects,
   balance after). Start is disabled with a visible reason while another research is active or the
   R$ do not suffice. The Lab section: today's rate, range, converted-today, an amount input with
   the expected cash as you type, the conversion's progress and result.
7. **`/bank`.** A defaulted-loan warning (`role="alert"`) that also disables the form; bank cards
   with a rate meter (`role="meter"`, value text in words), a 7-day sparkline (`role="img"`, trend
   and values in its label), limits and terms; locked banks name their research (from the research
   overview) with a link to `/research`. The loan form (amount, term select from the bank's terms,
   live quote); loan cards with figures, missed-installment warning, installments on demand
   (`aria-expanded` disclosure reading `GET /loans/{id}`), partial repayment with the new weekly
   payment, repay all after an inline confirm, and a shorten dialog previewing the new weekly
   payment.
8. **Fleet.** `AircraftModel` gains `locked` and `unlockResearchId` (optional). A locked model shows
   a lock (role img "Locked"), "Locked: finish the research X to order this model." and a link to
   `/research`; Buy is disabled and described by that sentence. `fleet.model_locked` from the
   server (a stale catalogue) shows the same sentence in the buy dialog. Research names are read
   (`useResearchNames`, `researchKeys.overview()`) only when a model has an `unlockResearchId`.
9. **Operations.** `StudyAccepted` and `Study` gain `baseCost` and `discountPercent` (optional). With
   a discount the fee reads "~~10,000~~ 7,000 cash −30 %" (struck base, charged cost, badge, a
   spoken label), while paying and on the result.
10. **Navigation and shared UI.** `paths.research` and `paths.bank` with routes in `App`; Research
    (with its badge) and Bank are live links in the action dock. `IconLink` puts a badge into the
    accessible name ("Research, 2 new"). `Dialog` and the clock hooks move to `shared/` and the
    fleet files re-export them.

## Consequences

- When ADR 0026, 0027 or 0028 settle a shape differently (the loan's optional fields, the Lab
  conversion's intermediate status, installment statuses), change the api module, the fixtures and
  the schema tests together.
- The client's checks (Lab range and balance, loan minimum and limit, terms, shorten bounds) copy
  the brief's rules for feedback only; the server stays the authority and every error code is
  mapped.
- Without `remaining` / `weeksLeft` on loans, the shorten and repayment previews say the figures
  are not known; without `paymentPending`, a repayment that the wallet rejects ends in "Still
  processing" (the remaining amount never changes).
- The production bundle is over 500 kB (Vite's warning); route-level code splitting is a separate
  change.
