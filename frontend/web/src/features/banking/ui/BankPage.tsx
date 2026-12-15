import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { formatAmount } from "../../../shared/lib/format";
import { PollTuning } from "../../../shared/query/usePollUntilSettled";
import { paths } from "../../../shared/routing/paths";
import { Dialog } from "../../../shared/ui/Dialog";
import { researchLabel, useResearchNames } from "../../research/model/useResearchNames";
import { marketForecastEstimate } from "../../operations/model/forecast";
import { useForecast } from "../../operations/model/useForecast";
import { ForecastTable } from "../../operations/ui/ForecastTable";
import { useWallet } from "../../wallet/model/useWallet";
import { BANKING_ERRORS, LoanRequest } from "../api/bankingApi";
import { hasDefaulted, longestTermWeeks } from "../model/loans";
import { errorMessage, extendErrorMessage } from "../model/messages";
import { useBanks } from "../model/useBanks";
import { useLoanDetail } from "../model/useLoanDetail";
import { QUOTE_DEBOUNCE_MS, useLoanQuote } from "../model/useLoanQuote";
import { useLoans } from "../model/useLoans";
import { useMarketQuote } from "../model/useMarketQuote";
import { useRating } from "../model/useRating";
import { BankCard } from "./BankCard";
import { ExtendForm } from "./ExtendForm";
import { LoanCard } from "./LoanCard";
import { LoanForm } from "./LoanForm";
import { MarketLoanForm } from "./MarketLoanForm";
import { RatingCard } from "./RatingCard";
import { ShortenForm } from "./ShortenForm";

interface Props {
  /** Polling tuning for pending loans; tests shorten it. */
  pollOptions?: PollTuning;
  quoteDebounceMs?: number;
}

/**
 * The bank: every bank with today's rate, the loan form with a live quote, the player's loans with
 * installments, repayments, shortening and (round 10) extension, and a warning while a loan is in default. Round 12:
 * the market loans section (rating card, market-loan form with the forecast prefilled, the structural forecast). The page owns
 * the hooks; the widgets only get props.
 */
export function BankPage({ pollOptions, quoteDebounceMs = QUOTE_DEBOUNCE_MS }: Props) {
  const banks = useBanks();
  const loans = useLoans(pollOptions);
  const wallet = useWallet();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [draft, setDraft] = useState<LoanRequest | null>(null);
  const quote = useLoanQuote(draft, quoteDebounceMs);
  const [expanded, setExpanded] = useState<string | null>(null);
  const installments = useLoanDetail(expanded);
  const [shortening, setShortening] = useState<string | null>(null);
  const [extending, setExtending] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const rating = useRating();
  const forecast = useForecast();
  const [marketDraft, setMarketDraft] = useState<LoanRequest | null>(null);
  const marketQuote = useMarketQuote(marketDraft, quoteDebounceMs);

  useEffect(() => {
    document.getElementById("bank-title")?.focus();
  }, []);

  const bankList = banks.status === "ready" ? banks.banks : [];
  const names = useResearchNames(bankList.some((b) => !b.unlocked && b.unlockResearchId));
  const unlocked = bankList.filter((b) => b.unlocked);
  const selected = unlocked.find((b) => b.bankId === selectedId) ?? unlocked[0] ?? null;
  const loanList = loans.state.status === "ready" ? loans.state.loans : [];
  const defaulted = hasDefaulted(loanList);
  const bankNameOf = (bankId: string) => bankList.find((b) => b.bankId === bankId)?.name ?? bankId;
  const shorteningLoan = loanList.find((l) => l.loanId === shortening) ?? null;
  const extendingLoan = loanList.find((l) => l.loanId === extending) ?? null;
  const longestTermOf = (bankId: string) => longestTermWeeks(bankList.find((b) => b.bankId === bankId));

  const onDraftChange = useCallback((request: LoanRequest | null) => setDraft(request), []);
  const onMarketDraftChange = useCallback((request: LoanRequest | null) => setMarketDraft(request), []);
  const forecastData = forecast.status === "ready" ? forecast.data : null;
  const estimate = marketForecastEstimate(forecastData, marketQuote.status === "ready" ? marketQuote.quote.forecastGameDay : null);

  return (
    <main className="network">
      <nav className="network__nav" aria-label="Breadcrumb">
        <Link to={paths.home} className="network__back">
          <span aria-hidden="true">←</span> Back to Home
        </Link>
      </nav>
      <h1 id="bank-title" className="network__title" tabIndex={-1}>
        Bank
      </h1>

      {defaulted && (
        <div className="bank-warning" role="alert">
          <strong>A loan is in default.</strong> New loans are blocked until it is repaid. Repay it below.
        </div>
      )}
      {notice && (
        <p className="fleet__notice" role="status">
          {notice}
        </p>
      )}

      <section className="network__card" aria-labelledby="bank-banks-title">
        <h2 id="bank-banks-title" className="network__section-title">
          Banks
        </h2>
        {wallet && <p className="detail-section__hint">Your cash: {formatAmount(wallet.cash)}</p>}
        {banks.status === "loading" && (
          <p className="network__status" role="status">
            Loading the banks…
          </p>
        )}
        {banks.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(banks.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={banks.reload}>
              Try again
            </button>
          </div>
        )}
        {bankList.length > 0 && (
          <ul className="model-list" aria-label="Banks">
            {bankList.map((bank) => (
              <BankCard
                key={bank.bankId}
                bank={bank}
                researchName={bank.unlockResearchId ? researchLabel(bank.unlockResearchId, names) : null}
                selected={selected?.bankId === bank.bankId}
                onSelect={() => setSelectedId(bank.bankId)}
              />
            ))}
          </ul>
        )}
      </section>

      {selected && (
        <section className="network__card" aria-labelledby="bank-loan-title">
          <h2 id="bank-loan-title" className="network__section-title">
            New loan from {selected.name}
          </h2>
          <LoanForm
            key={selected.bankId}
            bank={selected}
            defaulted={defaulted}
            quote={quote}
            taking={loans.taking}
            onDraftChange={onDraftChange}
            onSubmit={async (request) => {
              setNotice(null);
              const error = await loans.take(request);
              if (error) return errorMessage(error);
              setNotice(`Loan of ${formatAmount(request.principal)} cash from ${selected.name} requested.`);
              return null;
            }}
          />
        </section>
      )}

      <section className="network__card" aria-labelledby="bank-market-title">
        <h2 id="bank-market-title" className="network__section-title">
          Market loans
        </h2>
        <p className="detail-section__hint">
          The financial markets lend on top of the banks' own limits, at a rate set by your credit rating. With each market loan you forecast your structural profit 8 game days
          ahead; that day, the forecast is judged and your rating moves.
        </p>
        {rating.status === "loading" && (
          <p className="network__status" role="status">
            Loading your rating…
          </p>
        )}
        {rating.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(rating.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={rating.reload}>
              Try again
            </button>
          </div>
        )}
        {rating.status === "ready" && <RatingCard rating={rating.rating} />}
        {unlocked.length > 0 && (
          <MarketLoanForm
            banks={unlocked}
            rating={rating.status === "ready" ? rating.rating : null}
            defaulted={defaulted}
            estimate={estimate}
            quote={marketQuote}
            taking={loans.takingMarket}
            onDraftChange={onMarketDraftChange}
            onSubmit={async (request) => {
              setNotice(null);
              const error = await loans.takeMarket(request);
              if (error) return errorMessage(error);
              setNotice(`Market loan of ${formatAmount(request.principal)} cash from ${bankNameOf(request.bankId)} requested, with a forecast of ${formatAmount(request.forecast)} cash.`);
              return null;
            }}
          />
        )}
        <h3 className="detail-section__title">Structural forecast</h3>
        {forecast.status === "loading" && <p className="field__hint">Loading the forecast…</p>}
        {forecast.status === "error" && (
          <div className="network__status">
            <p className="network__error">The forecast could not be loaded.</p>
            <button type="button" className="button button--secondary button--small" onClick={forecast.reload}>
              Try again
            </button>
          </div>
        )}
        {forecastData && <ForecastTable forecast={forecastData} />}
      </section>

      <section className="network__card" aria-labelledby="bank-loans-title">
        <h2 id="bank-loans-title" className="network__section-title">
          Your loans
        </h2>
        {loans.state.status === "loading" && (
          <p className="network__status" role="status">
            Loading your loans…
          </p>
        )}
        {loans.state.status === "error" && (
          <div className="network__status">
            <p className="network__error" role="alert">
              {errorMessage(loans.state.error)}
            </p>
            <button type="button" className="button button--secondary button--small" onClick={loans.state.reload}>
              Try again
            </button>
          </div>
        )}
        {loans.state.status === "ready" && loanList.length === 0 && <p className="network__empty">No loan yet.</p>}
        {loanList.length > 0 && (
          <ul className="route-list" aria-label="Loans">
            {loanList.map((loan) => (
              <LoanCard
                key={loan.loanId}
                loan={loan}
                bankName={bankNameOf(loan.bankId)}
                cash={wallet?.cash ?? null}
                waiting={loans.waiting.has(loan.loanId)}
                slow={loans.slow.has(loan.loanId)}
                busy={loans.busy.has(loan.loanId)}
                installments={expanded === loan.loanId ? installments : null}
                onToggleInstallments={() => setExpanded((e) => (e === loan.loanId ? null : loan.loanId))}
                onRepay={async (amount) => {
                  const error = await loans.act({ kind: "repay", loanId: loan.loanId, amount });
                  return error ? errorMessage(error) : null;
                }}
                onRepayAll={async () => {
                  const error = await loans.act({ kind: "repayAll", loanId: loan.loanId });
                  return error ? errorMessage(error) : null;
                }}
                onShorten={() => setShortening(loan.loanId)}
                onExtend={() => setExtending(loan.loanId)}
                onRecheck={() => loans.recheck(loan.loanId)}
              />
            ))}
          </ul>
        )}
      </section>

      {shorteningLoan && (
        <Dialog title={`Shorten the loan from ${bankNameOf(shorteningLoan.bankId)}`} onClose={() => setShortening(null)}>
          <ShortenForm
            loan={shorteningLoan}
            onCancel={() => setShortening(null)}
            onConfirm={async (weeks) => {
              const error = await loans.act({ kind: "shorten", loanId: shorteningLoan.loanId, weeks });
              if (error) return errorMessage(error);
              setShortening(null);
              setNotice(`The loan is ${weeks} week${weeks === 1 ? "" : "s"} shorter.`);
              return null;
            }}
          />
        </Dialog>
      )}

      {extendingLoan && (
        <Dialog title={`Extend the loan from ${bankNameOf(extendingLoan.bankId)}`} onClose={() => setExtending(null)}>
          <ExtendForm
            loan={extendingLoan}
            longestTerm={longestTermOf(extendingLoan.bankId)}
            onCancel={() => setExtending(null)}
            onConfirm={async (weeks) => {
              const before = extendingLoan;
              const result = await loans.extend(before.loanId, weeks);
              if (result.error?.code === BANKING_ERRORS.loanNotFound) {
                // The loan left the list: close the dialog and say why on the page.
                setExtending(null);
                setNotice(extendErrorMessage(result.error));
                return null;
              }
              if (result.error) return extendErrorMessage(result.error);
              setExtending(null);
              const extra = Math.max(0, result.loan.charges - before.charges);
              setNotice(
                `The loan is ${weeks} week${weeks === 1 ? "" : "s"} longer. Extra charges: ${formatAmount(extra)} cash. New weekly payment: ${formatAmount(result.loan.weeklyPayment)} cash.`
              );
              return null;
            }}
          />
        </Dialog>
      )}
    </main>
  );
}
