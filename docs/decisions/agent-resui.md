# Decisions log: Agent 3 (frontend, round 8, branch feature/research-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0029. The contract is
`docs/next/round-8-research-loans-brief.md` (the Frontend rule, section D, the HTTP API tables of
sections A and B, section C items 1 and 2). research-service, banking-service and the fleet /
operations changes are built in parallel and were not available (no web DTO was committed on their
branches when this round started), so every new call is mocked in tests.

## 0. Plan

1. **Wallet slice** `features/wallet`: `GET /api/wallets/me` (exists since round 2, routed by the
   gateway) with a zod schema, `walletKeys`, `useWallet`. It gives the R$ balance on `/research`
   and the cash on `/bank`. "Invalidate the wallet" means `walletKeys.all` **and** `homeKeys.all`
   (Home's currency bar carries the wallet too). Decision 1.
2. **Research slice** `features/research`:
   - `api/researchApi.ts`: zod schemas for `GET /research`, `GET /research/{id}`, the start 202,
     `GET /research/lab`, the conversion 202 and `GET /research/lab/conversions/{id}`; types by
     `z.infer`; additive / unfrozen fields `.nullable().optional()`; `RESEARCH_ERRORS`.
   - `model/queryKeys.ts`: one `researchKeys` object (overview, item poll, lab, conversion poll)
     and `researchMutations`.
   - plain tested rules: `status.ts` (status → label and tone), `prerequisites.ts` (names, missing
     ones, the sentence), `effects.ts` (effect in words), `time.ts` (duration, countdown, poll
     phase), `lab.ts` (expected cash `floor(rp × ratePerMille / 1000)`, draft validation),
     `messages.ts` (every `research.*` code).
   - hooks: `useResearch` (overview + start mutation + active-research polling), `useLab`
     (lab state + conversion mutation + conversion polling).
   - UI: `ResearchPage` (`/research`): header with budget, R$ balance, lab level and discount
     totals; active research card with countdown; the tree by track then level; start through a
     confirm dialog; `LabPanel`.
3. **Banking slice** `features/banking`:
   - `api/bankingApi.ts`: schemas for banks, quote, loan 202, loan list / detail, repayment 202,
     shorten 200; `BANKING_ERRORS`.
   - `model/queryKeys.ts`: one `bankingKeys` object and `bankingMutations`.
   - plain tested rules: `rates.ts` (bp → percent, gauge position, sparkline points), `loans.ts`
     (draft validation, shorten preview `ceil(remaining / weeksLeft)`, loan status words, poll stop
     conditions), `messages.ts` (every `banking.*` code).
   - hooks: `useBanks`, `useLoanQuote` (debounced value → `useQuery`), `useLoans` (list, take,
     repay, repay all, shorten, polling of pending loans).
   - UI: `BankPage` (`/bank`): defaulted banner, bank cards (gauge, sparkline, terms, limit, lock
     naming the research with a link), loan form with live quote, loan list with installments and
     actions, shorten dialog with the new weekly payment.
4. **Fleet**: `AircraftModel` gains `locked` and `unlockResearchId` (`.nullable().optional()`);
   the catalogue shows a lock, the research needed (named from the research overview when it is
   cached / loadable, else its id) with a link; Buy disabled with that reason
   (`aria-describedby`); `fleet.model_locked` maps to the same sentence.
5. **Operations**: `StudyAccepted` and `Study` gain `baseCost` and `discountPercent`
   (`.nullable().optional()`); a plain `feeView` rule; struck base fee, discounted fee and percent.
6. **Navigation**: `paths.research`, `paths.bank`, routes in `App`, live Research and Bank links in
   the action dock.
7. **Shared**: `Dialog` and the clock hooks move to `shared/` (the fleet files re-export them, so
   no fleet import changes and nothing is deleted); `useDebouncedValue` in `shared/lib`.
8. Tests as listed in the brief; ARCHITECTURE.md section 6 and ADR 0029; `npm ci ; npm test ;
   npm run build`; `DONE-resui.md` last.

## 1. What "invalidate the wallet" means

- Options: (a) only `homeKeys.all`, as rounds 6 and 7 did (Home carries the wallet); (b) a new
  `features/wallet` slice reading `GET /api/wallets/me` with `walletKeys`, invalidating both
  (Recommended).
- Chosen: (b). `/research` needs the R$ balance and `/bank` the cash; the brief says "the R$
  balance (from the wallet response)". `GET /api/wallets/me` exists since round 2 and is routed by
  the gateway. `invalidateWallet(queryClient)` invalidates `walletKeys.all` and `homeKeys.all`.

## 2. Tolerant research schemas

- The overview's `active` is `.nullable().optional()` and read as null when absent;
  `prerequisites` and `effects` accept null or absence and become `[]`; `kind`, `startedAt`,
  `completesAt`, `requestId`, `cargoUnlocked` are `.nullable().optional()`. Statuses stay an enum
  of the five frozen states (section A); section D lists four, the fifth (`PAYMENT_PENDING`) is
  shown too as "Awaiting payment".

## 3. Effect kinds are strings

- Consumers must ignore unknown kinds (section A "Events"), so `kind` is `z.string()` and
  `effectText` has a sentence per frozen kind and "Another improvement" for the rest. Bank refs
  are worded by a small name map (the brief's five ids), unknown ids as they are.

## 4. Lab conversion status is a string

- The brief names only COMPLETED and CANCELLED (the stop condition), not the saga's intermediate
  state(s). An enum would turn an unexpected intermediate name into a contract error, so the
  status is a non-empty string and `isConversionSettled` checks the two final names.

## 5. Polling the active research (Recommended: the delivery pattern of ADR 0022)

- `researchPhase(active, now)`: `payment` (PAYMENT_PENDING, `DEFAULT_POLL`, stops once it is no
  longer PAYMENT_PENDING), `countdown` (IN_PROGRESS before `completesAt`: nothing is read, a
  local clock ticks the text, `useWakeAt` re-renders once at `completesAt`), `completion`
  (IN_PROGRESS at/after `completesAt` or without it: `COMPLETION_POLL`, every 3 s, give up after
  2 min, stops at DONE or any settled status). Each phase gets its own poll id so the completion
  poll has a fresh timeout. Every read is written into the overview; a settled research re-reads
  the tree (it may unlock others) and invalidates the wallet (rejected debit, refund).

## 6. Start rules

- The 202 writes PAYMENT_PENDING into the overview (item and `active`) and invalidates the
  wallet. A 409 (`research.busy`, `locked`, `already_done`) re-reads the tree and is shown in the
  confirm dialog in words. Start is disabled with a visible reason (`aria-describedby`) while
  another research is active or when the known R$ balance is below the cost; the server stays the
  authority. The confirm dialog shows cost, duration, effects and the balance after.

## 7. The loan shape

- The brief freezes the bank and quote shapes, the 202 and the events, but says only "loans /
  one with installments" for `GET /loans`. Required: `loanId, bankId, status, principal,
  annualRateBp, charges, total, weeklyPayment, termWeeks` (all named by the 202 and
  `LoanDisbursed`). `.nullable().optional()`: `remaining`, `weeksLeft`, `consecutiveMisses`,
  `paymentPending`, `nextInstallmentAt`, `createdAt`, `installments`. Installments are
  `{ installment, amount, status, penalty?, dueAt?, paidAt? }` (the event fields), with `status`
  a string (only PAID and MISSED are named). Features that need an optional field (shorten
  preview, repayment preview) say so when it is missing.

## 8. Live quote

- `useLoanQuote(request)`: the request is debounced 400 ms (`useDebouncedValue`, a timer) and
  keys a `useQuery` (`bankingKeys.quotes.quote(bank, principal, term)`, `STALE_TIME.quote`). An
  invalid draft (client rules: minimum 10,000, at most `availableToBorrow`, a term of the bank,
  no defaulted loan) asks nothing; an answer for an older draft is never shown.

## 9. Loan poll stop condition

- New loan: settled once not PENDING_DISBURSEMENT. Repayment (partial or all): settled once
  `paymentPending` is false; when the backend does not send that flag, once `remaining` differs
  from before the repayment or the loan is CLOSED. The seed of a repayment is marked pending.
  Loans found PENDING_DISBURSEMENT on load are polled too. On settle: list, that loan's detail,
  banks (what they still lend) and wallet are invalidated. Shorten answers 200: the loan is
  written into the list, then the same keys are invalidated. Poll keys
  (`bankingKeys.loans.poll(id)`) are apart from the list so invalidating the list never re-reads a
  poll.

## 10. Shorten and repayment previews

- `shortenedWeeklyPayment(remaining, weeksLeft, weeks) = ceil(remaining / (weeksLeft − weeks))`,
  at least one week left, the backend rule of section B. `weeklyPaymentAfterRepayment` uses
  `ceil((remaining − amount) / weeksLeft)`. Both are plain functions with boundary tests.

## 11. Naming the research a lock needs

- `useResearchNames(enabled)` reads `researchKeys.overview()` (the research feature's key, the
  same cache entry as `/research`), only while something needs a name (a locked bank; a model with
  `unlockResearchId`). Missing names fall back to the id. Fleet and bank tests that have nothing
  locked never read it.

## 12. Locked models

- `lockedModelText(name)` is the one sentence for the disabled Buy button (linked by
  `aria-describedby`) and for the server's `fleet.model_locked` (BuyForm passes the research name;
  `FLEET_ERROR_MESSAGES` holds the nameless form). The card shows a lock icon (role img "Locked")
  and a "Go to research" link.

## 13. Discounted study fees

- `feeView(study)` shows the discount only when `discountPercent > 0` and `baseCost` is known:
  base struck through (`<s>`), charged `cost`, "−30 %" badge, and an accessible label in words. Shown
  while paying and on the result. Without a discount the plain fee text is unchanged.

## 14. Shared Dialog and clock

- Research and bank need the modal and the clock hooks. They move to `shared/ui/Dialog.tsx` and
  `shared/lib/useClock.ts`; the fleet files re-export them (no fleet import changed, no file
  deleted).

## 15. Action dock

- Research becomes a live `IconLink` to `/research` keeping its badge; a Bank link (`¤`) is added.
  `IconLink` now names a badge in the link's accessible name ("Research, 2 new") instead of
  reading the bare number into the name.

## 16. Lab form

- Client checks: whole amount, `minRp..maxRp`, the known R$ balance, not converted today. The 202
  sets `convertedToday` in the cache at once; the terms are re-read when the conversion settles
  and after `research.lab_limit`. The expected cash is `floor(rp × ratePerMille / 1000)` and is
  shown as you type and on the button.

## 17. Build warning

- `npm run build` warns that the main chunk is over 500 kB (511 kB, 152 kB gzipped); whether it
  already did before this round was not checked. Code splitting by route is a separate change;
  left as is and reported.
