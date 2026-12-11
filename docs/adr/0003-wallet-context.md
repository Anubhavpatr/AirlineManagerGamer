# ADR 0003: Wallet context (wallet-service)

> **Update:** the credit and debit part deferred below is built in
> [ADR 0006](0006-wallet-credit-debit.md) (commands on `wallet.wallet.commands.v1`, answers
> `WalletCredited` / `WalletDebited` / `WalletDebitRejected`, idempotency by `requestId`).

- Status: accepted
- Date: 2026-12-11

## Purpose

The Wallet context (Core) owns all balances of one player: what the Home screen's currency bar
shows. It is a Customer of the Player context.

## Ubiquitous language

- **Wallet**: all balances of one player. One wallet per player, same id (`playerId`).
- **Currency**: `CASH`, `CREDITS`, `PRESTIGE`, `RESEARCH_POINTS` (the `Currency` enum).
- **Money**: an amount of one currency in whole units (`long`, never negative, never `double`).
- **Starting balances**: what every new wallet holds.
- **Credit / debit**: add to / take from one balance. A wallet never goes negative (no overdraft).

## Aggregate

`Wallet`: player id, a balance for every currency, opened/updated time. Invariants: every currency
present, no balance below zero (`wallet.insufficient_funds`), no overflow
(`wallet.balance_overflow`). Stored as `wallet` plus one `wallet_balance` row per currency
(`CHECK (amount >= 0)`), so adding or renaming a currency is a migration, not a column rename.
Pessimistic locking (ADR 0001): opening takes an advisory lock on the player id; use cases that
credit or debit must load the wallet with `PESSIMISTIC_WRITE`.

## Starting balances (placeholder)

Configured in `app.wallet.starting-balances` (startup fails if a currency is missing or negative).
**Placeholder values, to be replaced by game design:**

| Currency | Start |
|---|---|
| `CASH` | 5,000,000 |
| `CREDITS` | 100 |
| `PRESTIGE` | 0 |
| `RESEARCH_POINTS` | 0 |

Changing them affects only wallets opened afterwards.

## Events

Published on `wallet.wallet.events.v1`, key `playerId`:

- `wallet.WalletOpened` v1: `playerId`, `balances` (currency name → whole units, every currency).

Consumed: `player.PlayerCreated` v1 from `player.player.events.v1`, consumer group
`wallet-service`; other player events are ignored. Duplicate deliveries are dropped by `eventId`
(inbox); a second `PlayerCreated` for a player who has a wallet changes nothing. Unprocessable
records go to `player.player.events.v1.wallet-service.dlt`.

## API

`GET /api/wallets/me`: `{playerId, cash, credits, prestige, researchPoints}`, the Home screen's
`wallet` block. `404 wallet.not_found` for the moment between registration and wallet opening.
Player id only from the JWT `sub`.

## Storage

Own PostgreSQL schema `wallet` (`spring.flyway.schemas=wallet`, JDBC `currentSchema=wallet`).

## Deferred to phase 5

`wallet.credit(...)` and `wallet.debit(...)` exist in the domain, with their invariants tested,
and record the domain events `WalletCredited` / `WalletDebited`. Not built yet:

- use cases, endpoints and `findByIdForUpdate`: nothing in the game earns or spends money yet;
- the integration payloads of `WalletCredited` / `WalletDebited` and `WalletDebitRejected`:
  designed with the route-opening saga, which also defines how a debit request and its reply are
  correlated. Until then `OutboxDomainEventPublisher` refuses to publish them.
