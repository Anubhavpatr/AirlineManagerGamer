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
