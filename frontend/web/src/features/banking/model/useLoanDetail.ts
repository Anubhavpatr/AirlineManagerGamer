import { useQuery } from "@tanstack/react-query";
import { getLoan, Installment } from "../api/bankingApi";
import { bankingKeys } from "./queryKeys";

export type InstallmentsState = { status: "loading" } | { status: "error" } | { status: "ready"; installments: Installment[] };

/** A loan with its installments (`GET /loans/{id}`), read only while its disclosure is open. */
export function useLoanDetail(loanId: string | null): InstallmentsState | null {
  const query = useQuery({ queryKey: bankingKeys.loans.detail(loanId ?? "none"), queryFn: () => getLoan(loanId!), enabled: loanId !== null });
  if (loanId === null) return null;
  if (query.data) return { status: "ready", installments: query.data.installments ?? [] };
  if (query.isError && !query.isFetching) return { status: "error" };
  return { status: "loading" };
}
